package com.sparrow.scheduler.admin.core.scheduler;

import com.sparrow.scheduler.admin.core.retry.RetryManager;
import com.sparrow.scheduler.admin.core.router.RouterFactory;
import com.sparrow.scheduler.admin.core.wheel.PersistentTimeWheel;
import com.sparrow.scheduler.admin.entity.ExecutorNode;
import com.sparrow.scheduler.admin.entity.SchedulerTask;
import com.sparrow.scheduler.admin.entity.SchedulerTaskLog;
import com.sparrow.scheduler.admin.enums.LogStatusEnum;
import com.sparrow.scheduler.admin.enums.NodeStatusEnum;
import com.sparrow.scheduler.admin.enums.RouteStrategyEnum;
import com.sparrow.scheduler.admin.mapper.SchedulerTaskLogMapper;
import com.sparrow.scheduler.admin.service.ExecutorNodeService;
import com.sparrow.scheduler.common.monitor.MetricsManager;
import com.sparrow.scheduler.common.util.SnowflakeIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 任务执行路由器
 * <p>
 * 负责将调度任务路由到具体的执行器节点执行，支持三种执行模式：
 * <ul>
 *   <li>单节点模式：选择一个节点执行</li>
 *   <li>广播模式：所有在线节点都执行完整任务逻辑</li>
 *   <li>分片模式：每个节点执行一个分片，支持按权重分配</li>
 * </ul>
 *
 * @author Sparrow Scheduler Team
 * @version 2.0.0
 */
@Slf4j
@Component
@SuppressWarnings("unchecked")
public class TaskExecutorRouter {

    // ==================== 常量定义 ====================

    private static final String EXECUTOR_RUN_PATH = "/api/run";
    private static final String EXECUTOR_JOBS_PATH = "/api/jobs";
    private static final int DEFAULT_TIMEOUT_SECONDS = 60;
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 30000;
    private static final int BROADCAST_THREAD_POOL_SIZE = 20;

    // ==================== 成员变量 ====================

    private final ExecutorNodeService nodeService;
    private final SchedulerTaskLogMapper logMapper;
    private final SnowflakeIdGenerator idGenerator;
    private final RestTemplate restTemplate;
    private final RetryManager retryManager;
    private final BlockStrategyManager blockStrategyManager;
    private final RouterFactory routerFactory;
    /**
     * 持久化时间轮：用于调度异步重试，替换掉原来阻塞式的 Thread.sleep()
     */
    private final PersistentTimeWheel persistentTimeWheel;

    /**
     * 广播/分片执行线程池
     */
    private final ExecutorService broadcastExecutor;

    // ==================== 构造函数 ====================

    public TaskExecutorRouter(ExecutorNodeService nodeService,
                               SchedulerTaskLogMapper logMapper,
                               SnowflakeIdGenerator idGenerator,
                               RetryManager retryManager,
                               BlockStrategyManager blockStrategyManager,
                               RouterFactory routerFactory,
                               PersistentTimeWheel persistentTimeWheel) {
        this.nodeService = nodeService;
        this.logMapper = logMapper;
        this.idGenerator = idGenerator;
        this.retryManager = retryManager;
        this.blockStrategyManager = blockStrategyManager;
        this.routerFactory = routerFactory;
        this.persistentTimeWheel = persistentTimeWheel;
        // 执行器专用 HTTP 客户端：连接5s/读30s（避免业务执行器 hang 住占用路由线程）
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(CONNECT_TIMEOUT_MS);
        factory.setReadTimeout(READ_TIMEOUT_MS);
        this.restTemplate = new RestTemplate(factory);
        this.broadcastExecutor = Executors.newFixedThreadPool(BROADCAST_THREAD_POOL_SIZE);
    }

    // ==================== 公共方法 ====================

    /**
     * 拉取执行器应用上注册的 jobName 列表（供前端下拉选择）
     * 从该应用的任一在线节点调用 /api/jobs 接口获取 @SparrowJob 注册的任务标识
     *
     * @param appId 执行器应用ID
     * @return jobName 列表；节点不可用或无任务时返回空列表
     */
    @SuppressWarnings("unchecked")
    public List<String> fetchJobsFromExecutor(Long appId) {
        try {
            List<ExecutorNode> nodes = getOnlineNodes(appId);
            if (nodes == null || nodes.isEmpty()) {
                log.warn("[拉取Job列表] 执行器应用无在线节点: appId={}", appId);
                return Collections.emptyList();
            }
            ExecutorNode node = nodes.get(0);
            String url = buildExecutorUrl(node.getAddress()).replace(EXECUTOR_RUN_PATH, EXECUTOR_JOBS_PATH);
            try {
                ResponseEntity<Map> response = restTemplate.exchange(url, HttpMethod.GET, null, Map.class);
                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    Object data = response.getBody().get("data");
                    if (data instanceof Collection) {
                        List<String> jobs = new ArrayList<>();
                        for (Object o : (Collection<?>) data) {
                            jobs.add(String.valueOf(o));
                        }
                        Collections.sort(jobs);
                        return jobs;
                    }
                }
            } catch (RestClientException e) {
                log.warn("[拉取Job列表] 调用执行器失败: url={}, error={}", url, e.getMessage());
            }
            return Collections.emptyList();
        } catch (Exception e) {
            log.warn("[拉取Job列表] 异常: appId={}, error={}", appId, e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * 执行调度任务（异步）
     * 根据执行模式选择不同的执行策略
     */
    @Async("taskExecutor")
    public void executeTask(SchedulerTask task, TaskExecutionParams params) {
        // 1. 阻塞策略检查
        BlockStrategyManager.CheckResult blockResult = blockStrategyManager.checkBlock(task);
        if (!blockResult.isAllowed()) {
            log.info("[任务调度] 被阻塞策略拦截: taskId={}, action={}, reason={}",
                    task.getTaskId(), blockResult.getAction(), blockResult.getReason());
            
            // 记录跳过/丢弃日志
            Long logId = createExecutionLog(task, params);
            SchedulerTaskLog skipLog = new SchedulerTaskLog();
            skipLog.setLogId(logId);
            skipLog.setFinishTime(java.time.LocalDateTime.now());
            skipLog.setStatus(blockResult.getAction() == BlockStrategyManager.BlockAction.SKIP 
                    ? LogStatusEnum.SKIPPED.getCode() 
                    : LogStatusEnum.DISCARDED.getCode());
            skipLog.setErrorMsg(blockResult.getReason());
            logMapper.updateById(skipLog);
            
            MetricsManager.recordTaskTrigger(task.getTaskType(), "blocked");
            return;
        }

        RouteStrategyEnum strategy = RouteStrategyEnum.getByCode(task.getRouteStrategy());
        if (strategy == null) {
            strategy = RouteStrategyEnum.FIRST;
        }

        try {
            // 获取在线执行节点
            List<ExecutorNode> onlineNodes = getOnlineNodes(task.getExecutorAppId());
            if (onlineNodes.isEmpty()) {
                log.warn("No online executor nodes for appId: {}", task.getExecutorAppId());
                // 无可用节点时同样落一条失败日志，避免执行记录凭空消失
                Long logId = createExecutionLog(task, params);
                updateLogFailed(logId, null, "无可用执行器节点");
                MetricsManager.recordTaskTrigger(task.getTaskType(), "no_executor");
                return;
            }

            // 根据执行模式分发
            switch (strategy) {
                case BROADCAST:
                    executeBroadcast(task, onlineNodes, params);
                    break;
                case SHARDING:
                    executeSharding(task, onlineNodes, params);
                    break;
                default:
                    executeSingleNode(task, onlineNodes, params, strategy);
                    break;
            }

        } catch (Exception e) {
            log.error("Task execution error: taskId={}, error={}", task.getTaskId(), e.getMessage(), e);
            MetricsManager.recordTaskTrigger(task.getTaskType(), "fail");
        }
    }

    // ==================== 单节点执行 ====================

    /**
     * 单节点执行（整合阻塞策略和重试管理器）
     * <p>
     * 注意：从本版本开始，重试基于 PersistentTimeWheel 异步调度，
     * 原 Thread.sleep() 阻塞等待已移除，避免任务执行线程被 sleep 占满。
     */
    private void executeSingleNode(SchedulerTask task, List<ExecutorNode> nodes,
                                    TaskExecutionParams params, RouteStrategyEnum strategy) {
        Long logId;
        try {
            // 创建执行日志
            logId = createExecutionLog(task, params);
            params.setLogId(logId);

            // 选择执行节点
            ExecutorNode selectedNode = selectNodeByStrategy(strategy, task, nodes);
            if (selectedNode == null) {
                updateLogFailed(logId, null, "无可用执行节点");
                MetricsManager.recordTaskTrigger(task.getTaskType(), "no_executor");
                return;
            }

            // 构造重试上下文，并立即开始第0次尝试
            RetryContext ctx = new RetryContext();
            ctx.task = task;
            ctx.params = params;
            ctx.currentRetryCount = 0;
            ctx.maxRetry = task.getRetryCount() != null ? task.getRetryCount() : 0;
            ctx.originalLogId = logId;
            ctx.currentLogId = logId;
            ctx.availableNodes = new ArrayList<>(1);
            ctx.availableNodes.add(selectedNode);
            ctx.overallStartTimeMs = System.currentTimeMillis();

            doAttemptOnceAndScheduleRetry(ctx);
        } catch (Exception e) {
            log.error("Task execution submit error: taskId={}", task.getTaskId(), e);
        }
    }

    /**
     * 任务重试上下文（一次「尝试+可能的重试调度」所需要的所有状态）。
     * 因为要通过时间轮 Runnable 闭包携带状态，包装成 POJO 更清晰。
     */
    @lombok.Data
    private static class RetryContext {
        SchedulerTask task;
        TaskExecutionParams params;
        int currentRetryCount;
        int maxRetry;
        Long originalLogId;
        Long currentLogId;
        List<ExecutorNode> availableNodes;
        long overallStartTimeMs;
    }

    /**
     * 执行「一次」尝试 + 失败时调度下一次重试。
     * <p>
     * 语义：
     * - 成功：更新日志为成功，更新指标 return
     * - 失败但可重试：用 RetryManager 算 delayMs，把「下一次自己」提交到 PersistentTimeWheel
     * - 失败且不可重试：更新日志失败 + failover 处理 + return
     */
    private void doAttemptOnceAndScheduleRetry(final RetryContext ctx) {
        if (ctx.availableNodes.isEmpty()) {
            failFinal(ctx, "无可用执行器节点");
            return;
        }
        SchedulerTask task = ctx.task;
        ExecutorNode currentNode = ctx.availableNodes.get(0);
        try {
            ExecutorCallResult result = callExecutor(task, ctx.params, currentNode);

            // ---- 成功 ----
            if (result.isSuccess()) {
                long costMs = result.getCostMs() != null ? result.getCostMs()
                        : (System.currentTimeMillis() - ctx.overallStartTimeMs);
                updateLogSuccessWithResult(ctx.currentLogId, currentNode.getAddress(), costMs, result.getResult());
                MetricsManager.recordTaskExecution(
                        String.valueOf(task.getTaskId()),
                        currentNode.getAddress(),
                        costMs);
                MetricsManager.recordTaskTrigger(task.getTaskType(), "success");
                log.info("[真实执行] 任务执行成功 (含{}次重试): taskId={}, node={}, costMs={}, result={}",
                        ctx.currentRetryCount, task.getTaskId(), currentNode.getAddress(), costMs, result.getResult());
                return;
            }

            // ---- 被阻塞策略拦截：不算失败，写 SKIPPED，不重试 ----
            if (result.isBlocked()) {
                updateLogByCallback(ctx.currentLogId, LogStatusEnum.SKIPPED.getCode(),
                        result.getCostMs(), null, result.getErrorMsg());
                // 回填 executorAddress（updateLogByCallback 本身不设地址）
                fillExecutorAddress(ctx.currentLogId, currentNode.getAddress());
                MetricsManager.recordTaskTrigger(task.getTaskType(), "blocked");
                return;
            }

            // ---- 超时或普通业务失败：透传执行器返回的具体错误信息，不再用通用"执行失败"覆盖 ----
            Integer status = result.isTimeout() ? LogStatusEnum.TIMEOUT.getCode() : LogStatusEnum.FAILED.getCode();
            updateLogByCallback(ctx.currentLogId, status, result.getCostMs(), null, result.getErrorMsg());
            fillExecutorAddress(ctx.currentLogId, currentNode.getAddress());
            log.warn("[真实执行] 任务执行失败: taskId={}, node={}, timeout={}, error={}",
                    task.getTaskId(), currentNode.getAddress(), result.isTimeout(), result.getErrorMsg());

            SchedulerTaskLog failLog = safeGetLog(ctx.currentLogId, ctx.currentRetryCount);
            failLog.setStatus(status);
            Exception causeEx = result.isTimeout()
                    ? new RuntimeException("执行超时: " + result.getErrorMsg())
                    : new RuntimeException(result.getErrorMsg());
            if (!retryManager.shouldRetry(task, failLog, causeEx)) {
                MetricsManager.recordTaskTrigger(task.getTaskType(), "fail");
                return;
            }
            scheduleNextRetry(ctx, failLog, causeEx);
        } catch (ExecutorUnavailableException e) {
            // ---- 节点不可用：Failover 切走这个节点 ----
            log.warn("[执行路由] 节点不可用，Failover: taskId={}, nodeId={}, error={}",
                    task.getTaskId(), currentNode.getNodeId(), e.getMessage());
            markNodeOffline(currentNode);
            ctx.availableNodes.removeIf(n -> n.getNodeId().equals(currentNode.getNodeId()));

            // 节点不可达时也先把错误信息写入日志（便于排查）
            updateLogFailed(ctx.currentLogId, currentNode.getAddress(), "节点不可达: " + e.getMessage());

            if (ctx.availableNodes.isEmpty()) {
                SchedulerTaskLog failLog = safeGetLog(ctx.currentLogId, ctx.currentRetryCount);
                failLog.setStatus(LogStatusEnum.FAILED.getCode());
                if (retryManager.shouldRetry(task, failLog, e)) {
                    // 重新拉取在线节点，如果有就替换，没就调度稍后重试
                    List<ExecutorNode> reconnected = getOnlineNodes(task.getExecutorAppId());
                    if (!reconnected.isEmpty()) {
                        ctx.availableNodes.add(reconnected.get(0));
                    }
                    scheduleNextRetry(ctx, failLog, e);
                } else {
                    retryManager.markMaxRetryFailed(ctx.currentLogId, ctx.currentRetryCount, e.getMessage());
                    MetricsManager.recordTaskTrigger(task.getTaskType(), "fail");
                }
            } else {
                // 有其他备选节点，立即切换节点再尝试（不 sleep，也不累计重试次数）
                log.info("[执行路由] Failover到备选节点: taskId={}, nextNode={}",
                        task.getTaskId(), ctx.availableNodes.get(0).getAddress());
                doAttemptOnceAndScheduleRetry(ctx);
            }
        } catch (Exception e) {
            // ---- 通用异常重试 ----
            log.error("[执行路由] 任务异常: taskId={}, retry={}/{}, error={}",
                    task.getTaskId(), ctx.currentRetryCount, ctx.maxRetry, e.getMessage());
            // 异常时也把错误信息和地址写入，不要让日志留空
            updateLogFailed(ctx.currentLogId, currentNode.getAddress(),
                    "执行异常: " + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()));
            SchedulerTaskLog failLog = safeGetLog(ctx.currentLogId, ctx.currentRetryCount);
            failLog.setStatus(LogStatusEnum.FAILED.getCode());
            if (retryManager.shouldRetry(task, failLog, e)) {
                scheduleNextRetry(ctx, failLog, e);
            } else {
                retryManager.markMaxRetryFailed(ctx.currentLogId, ctx.currentRetryCount, e.getMessage());
                MetricsManager.recordTaskTrigger(task.getTaskType(), "fail");
            }
        }
    }

    /** 回填执行器地址（独立一次 updateById，不影响其他已写字段） */
    private void fillExecutorAddress(Long logId, String executorAddress) {
        if (logId == null || executorAddress == null) {
            return;
        }
        try {
            SchedulerTaskLog addr = new SchedulerTaskLog();
            addr.setLogId(logId);
            addr.setExecutorAddress(executorAddress);
            logMapper.updateById(addr);
        } catch (Exception e) {
            log.warn("回填执行器地址失败: logId={}", logId, e);
        }
    }

    /** 成功时写入结果（同时保留 result 内容与 executorAddress） */
    private void updateLogSuccessWithResult(Long logId, String executorAddress, long costMs, String result) {
        SchedulerTaskLog taskLog = new SchedulerTaskLog();
        taskLog.setLogId(logId);
        taskLog.setExecutorAddress(executorAddress);
        taskLog.setFinishTime(LocalDateTime.now());
        taskLog.setCostMs(costMs);
        taskLog.setStatus(1);
        taskLog.setResult(result != null ? result : "执行成功");
        logMapper.updateById(taskLog);
    }

    /**
     * 终态失败：统一收敛写日志和指标
     */
    private void failFinal(RetryContext ctx, String reason) {
        retryManager.markMaxRetryFailed(ctx.currentLogId, ctx.currentRetryCount, reason);
        MetricsManager.recordTaskTrigger(ctx.task.getTaskType(), "fail");
        log.warn("[执行路由] 任务最终失败: taskId={}, reason={}", ctx.task.getTaskId(), reason);
    }

    /**
     * 从 DB 取失败日志，取不到就 new 一个，避免 NPE
     */
    private SchedulerTaskLog safeGetLog(Long logId, int retryCount) {
        SchedulerTaskLog failLog = logMapper.selectById(logId);
        if (failLog == null) {
            failLog = new SchedulerTaskLog();
            failLog.setLogId(logId);
            failLog.setRetryCount(retryCount);
        }
        return failLog;
    }

    /**
     * 用 PersistentTimeWheel 调度下一次重试：完全异步，不占用当前线程。
     */
    private void scheduleNextRetry(final RetryContext ctx, SchedulerTaskLog lastFailLog, Exception causeEx) {
        long retryDelayMs = retryManager.calculateRetryDelayMs(ctx.task, ctx.currentRetryCount);
        final int nextRetrySeq = ctx.currentRetryCount + 1;

        // 提前构造好新的执行日志（时间轮到期时已有 logId，便于追踪重试链）
        Long nextLogId = retryManager.createRetryLog(lastFailLog, ctx.task, nextRetrySeq);

        log.info("[异步重试调度] 任务将在{}ms后重试: taskId={}, retrySeq={}/{}, nextLogId={}",
                retryDelayMs, ctx.task.getTaskId(), nextRetrySeq, ctx.maxRetry, nextLogId);

        final RetryContext nextCtx = new RetryContext();
        nextCtx.task = ctx.task;
        // params 拷贝一份，更新 logId 为新重试的 logId
        TaskExecutionParams nextParams = new TaskExecutionParams(
                nextLogId,
                ctx.params.getTaskParam(),
                ctx.params.getShardIndex(),
                ctx.params.getShardTotal()
        );
        nextCtx.params = nextParams;
        nextCtx.availableNodes = ctx.availableNodes;
        nextCtx.currentRetryCount = nextRetrySeq;
        nextCtx.maxRetry = ctx.maxRetry;
        nextCtx.originalLogId = ctx.originalLogId;
        nextCtx.currentLogId = nextLogId;
        nextCtx.overallStartTimeMs = ctx.overallStartTimeMs;

        // 如果切换节点后 availableNodes 为空，尝试重新取在线节点作为兜底
        if (nextCtx.availableNodes.isEmpty()) {
            List<ExecutorNode> online = getOnlineNodes(ctx.task.getExecutorAppId());
            if (!online.isEmpty()) {
                nextCtx.availableNodes.add(online.get(0));
            }
        }

        String taskType = "EXECUTOR_RETRY";
        String bizParam = String.format(
                "{\"taskId\":%d,\"retrySeq\":%d,\"cause\":\"%s\"}",
                ctx.task.getTaskId(), nextRetrySeq,
                causeEx != null ? causeEx.getMessage().replace("\"", "'") : "execution_failed");

        persistentTimeWheel.addTask(retryDelayMs,
                () -> doAttemptOnceAndScheduleRetry(nextCtx),
                taskType, bizParam);

        MetricsManager.recordTaskTrigger(ctx.task.getTaskType(), "retry_scheduled");
    }

    // ==================== 广播模式 ====================

    /**
     * 广播模式执行
     * 所有在线节点都执行完整任务逻辑
     * 每个节点的执行日志分别记录
     */
    private void executeBroadcast(SchedulerTask task, List<ExecutorNode> nodes,
                                   TaskExecutionParams params) {
        log.info("Starting broadcast execution: taskId={}, nodeCount={}", task.getTaskId(), nodes.size());

        CountDownLatch latch = new CountDownLatch(nodes.size());
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failCount = new AtomicInteger(0);
        long broadcastStart = System.currentTimeMillis();

        for (int i = 0; i < nodes.size(); i++) {
            final ExecutorNode node = nodes.get(i);
            final int shardIndex = i;
            final int shardTotal = nodes.size();

            broadcastExecutor.submit(() -> {
                try {
                    // 为每个节点创建独立的执行日志
                    Long logId = createExecutionLog(task,
                            new TaskExecutionParams(null, params.getTaskParam(), shardIndex, shardTotal));

                    TaskExecutionParams nodeParams = new TaskExecutionParams(logId, params.getTaskParam(), shardIndex, shardTotal);

                    ExecutorCallResult result = callExecutor(task, nodeParams, node);
                    long costMs = result.getCostMs() != null ? result.getCostMs() : 0L;

                    if (result.isSuccess()) {
                        updateLogSuccessWithResult(logId, node.getAddress(), costMs, result.getResult());
                        successCount.incrementAndGet();
                        MetricsManager.recordTaskExecution(
                                String.valueOf(task.getTaskId()),
                                node.getAddress(),
                                costMs);
                        log.debug("Broadcast node executed: taskId={}, node={}, shard={}/{}, costMs={}, result={}",
                                task.getTaskId(), node.getAddress(), shardIndex, shardTotal, costMs, result.getResult());
                    } else if (result.isBlocked()) {
                        updateLogByCallback(logId, LogStatusEnum.SKIPPED.getCode(), costMs, null, result.getErrorMsg());
                        fillExecutorAddress(logId, node.getAddress());
                        successCount.incrementAndGet(); // 阻塞不算失败
                    } else {
                        // 超时或普通失败：透传执行器给出的具体错误信息
                        Integer status = result.isTimeout() ? LogStatusEnum.TIMEOUT.getCode() : LogStatusEnum.FAILED.getCode();
                        updateLogByCallback(logId, status, costMs, null, result.getErrorMsg());
                        fillExecutorAddress(logId, node.getAddress());
                        failCount.incrementAndGet();
                        log.warn("Broadcast node failed: taskId={}, node={}, shard={}/{}, timeout={}, error={}",
                                task.getTaskId(), node.getAddress(), shardIndex, shardTotal,
                                result.isTimeout(), result.getErrorMsg());
                    }

                } catch (ExecutorUnavailableException e) {
                    markNodeOffline(node);
                    log.warn("Broadcast node unavailable: taskId={}, node={}, error={}",
                            task.getTaskId(), node.getAddress(), e.getMessage());
                    // 注意：createExecutionLog 可能已经创建了 logId，这里尽力把错误写入（如果拿不到 logId 就不写，下次重试）
                    failCount.incrementAndGet();
                } catch (Exception e) {
                    log.error("Broadcast node execution failed: taskId={}, node={}", task.getTaskId(), node.getAddress(), e);
                    failCount.incrementAndGet();
                } finally {
                    latch.countDown();
                }
            });
        }

        try {
            latch.await(task.getTimeoutSeconds() != null ? task.getTimeoutSeconds() : DEFAULT_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        long totalCostMs = System.currentTimeMillis() - broadcastStart;
        log.info("Broadcast execution completed: taskId={}, totalNodes={}, success={}, fail={}, totalCostMs={}",
                task.getTaskId(), nodes.size(), successCount.get(), failCount.get(), totalCostMs);

        // 记录广播执行指标
        if (successCount.get() > 0) {
            MetricsManager.recordTaskTrigger(task.getTaskType(), "success");
        } else {
            MetricsManager.recordTaskTrigger(task.getTaskType(), "fail");
        }
    }

    // ==================== 分片模式 ====================

    /**
     * 分片模式执行
     * 根据在线节点数生成分片，每个节点执行一个分片
     * 支持按节点权重分配分片数量
     */
    private void executeSharding(SchedulerTask task, List<ExecutorNode> nodes,
                                  TaskExecutionParams params) {
        log.info("Starting sharding execution: taskId={}, nodeCount={}", task.getTaskId(), nodes.size());

        // 计算分片分配
        ShardAssignment assignment = calculateShardAssignment(task, nodes);
        CountDownLatch latch = new CountDownLatch(nodes.size());
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failCount = new AtomicInteger(0);
        long shardingStart = System.currentTimeMillis();

        for (int i = 0; i < nodes.size(); i++) {
            final ExecutorNode node = nodes.get(i);
            final List<Integer> nodeShards = assignment.getNodeShards(i);
            final int shardTotal = assignment.getTotalShards();

            broadcastExecutor.submit(() -> {
                try {
                    boolean nodeSuccess = true;

                    // 执行该节点负责的所有分片
                    for (int shardIndex : nodeShards) {
                        // 为每个分片创建独立的执行日志
                        Long logId = createExecutionLog(task,
                                new TaskExecutionParams(null, params.getTaskParam(), shardIndex, shardTotal));

                        TaskExecutionParams shardParams = new TaskExecutionParams(logId, params.getTaskParam(), shardIndex, shardTotal);

                        ExecutorCallResult result = callExecutor(task, shardParams, node);
                        long costMs = result.getCostMs() != null ? result.getCostMs() : 0L;

                        if (result.isSuccess()) {
                            updateLogSuccessWithResult(logId, node.getAddress(), costMs, result.getResult());
                            MetricsManager.recordTaskExecution(
                                    String.valueOf(task.getTaskId()),
                                    node.getAddress(),
                                    costMs);
                        } else if (result.isBlocked()) {
                            updateLogByCallback(logId, LogStatusEnum.SKIPPED.getCode(), costMs, null, result.getErrorMsg());
                            fillExecutorAddress(logId, node.getAddress());
                        } else {
                            // 超时或普通失败：透传执行器给出的具体错误信息
                            Integer status = result.isTimeout() ? LogStatusEnum.TIMEOUT.getCode() : LogStatusEnum.FAILED.getCode();
                            String shardError = String.format("分片%d/%d执行失败: %s",
                                    shardIndex, shardTotal,
                                    result.getErrorMsg() != null ? result.getErrorMsg() : "未知错误");
                            updateLogByCallback(logId, status, costMs, null, shardError);
                            fillExecutorAddress(logId, node.getAddress());
                            log.warn("Shard failed: taskId={}, node={}, shard={}/{}, timeout={}, error={}",
                                    task.getTaskId(), node.getAddress(), shardIndex, shardTotal,
                                    result.isTimeout(), result.getErrorMsg());
                            nodeSuccess = false;
                            break;
                        }

                        log.debug("Shard executed: taskId={}, node={}, shard={}/{}, costMs={}",
                                task.getTaskId(), node.getAddress(), shardIndex, shardTotal, costMs);
                    }

                    if (nodeSuccess) {
                        successCount.incrementAndGet();
                    } else {
                        failCount.incrementAndGet();
                    }

                } catch (ExecutorUnavailableException e) {
                    markNodeOffline(node);
                    failCount.incrementAndGet();
                    log.warn("Shard node unavailable: taskId={}, node={}, error={}",
                            task.getTaskId(), node.getAddress(), e.getMessage());
                } catch (Exception e) {
                    log.error("Shard node execution failed: taskId={}, node={}", task.getTaskId(), node.getAddress(), e);
                    failCount.incrementAndGet();
                } finally {
                    latch.countDown();
                }
            });
        }

        try {
            latch.await(task.getTimeoutSeconds() != null ? task.getTimeoutSeconds() : DEFAULT_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        long totalCostMs = System.currentTimeMillis() - shardingStart;
        log.info("Sharding execution completed: taskId={}, totalNodes={}, totalShards={}, successNodes={}, failNodes={}, totalCostMs={}",
                task.getTaskId(), nodes.size(), assignment.getTotalShards(),
                successCount.get(), failCount.get(), totalCostMs);

        // 记录分片执行指标
        if (successCount.get() > 0) {
            MetricsManager.recordTaskTrigger(task.getTaskType(), "success");
        } else {
            MetricsManager.recordTaskTrigger(task.getTaskType(), "fail");
        }
    }

    /**
     * 计算分片分配
     * 支持按节点权重分配分片数量
     */
    private ShardAssignment calculateShardAssignment(SchedulerTask task, List<ExecutorNode> nodes) {
        boolean weightSharding = task.getWeightSharding() != null && task.getWeightSharding();
        int totalShards;

        // 计算总分片数
        if (task.getShardCount() != null && task.getShardCount() > 0) {
            totalShards = task.getShardCount();
        } else {
            totalShards = nodes.size(); // 默认与节点数相同
        }

        if (weightSharding) {
            // 按权重分配
            return calculateWeightedSharding(nodes, totalShards);
        } else {
            // 平均分配
            return calculateEqualSharding(nodes, totalShards);
        }
    }

    /**
     * 平均分配分片
     */
    private ShardAssignment calculateEqualSharding(List<ExecutorNode> nodes, int totalShards) {
        int nodeCount = nodes.size();
        ShardAssignment assignment = new ShardAssignment(nodeCount, totalShards);

        int shardPerNode = totalShards / nodeCount;
        int remainder = totalShards % nodeCount;

        int shardIndex = 0;
        for (int i = 0; i < nodeCount; i++) {
            int count = shardPerNode + (i < remainder ? 1 : 0);
            for (int j = 0; j < count; j++) {
                assignment.assignShard(i, shardIndex++);
            }
        }

        return assignment;
    }

    /**
     * 按权重分配分片
     */
    private ShardAssignment calculateWeightedSharding(List<ExecutorNode> nodes, int totalShards) {
        int nodeCount = nodes.size();
        ShardAssignment assignment = new ShardAssignment(nodeCount, totalShards);

        // 计算总权重
        int totalWeight = 0;
        for (ExecutorNode node : nodes) {
            int weight = node.getWeight() != null && node.getWeight() > 0 ? node.getWeight() : 1;
            totalWeight += weight;
        }

        // 按权重分配分片
        int[] assignedShards = new int[nodeCount];
        int[] exactShards = new int[nodeCount];
        double[] fractions = new double[nodeCount];

        int assignedTotal = 0;
        for (int i = 0; i < nodeCount; i++) {
            int weight = nodes.get(i).getWeight() != null && nodes.get(i).getWeight() > 0 ? nodes.get(i).getWeight() : 1;
            double exact = (double) weight / totalWeight * totalShards;
            exactShards[i] = (int) Math.floor(exact);
            fractions[i] = exact - exactShards[i];
            assignedShards[i] = exactShards[i];
            assignedTotal += exactShards[i];
        }

        // 分配剩余分片（按小数部分大小分配）
        int remaining = totalShards - assignedTotal;
        Integer[] indices = new Integer[nodeCount];
        for (int i = 0; i < nodeCount; i++) {
            indices[i] = i;
        }
        Arrays.sort(indices, (a, b) -> Double.compare(fractions[b], fractions[a]));

        for (int i = 0; i < remaining; i++) {
            assignedShards[indices[i]]++;
        }

        // 分配分片索引
        int shardIndex = 0;
        for (int i = 0; i < nodeCount; i++) {
            for (int j = 0; j < assignedShards[i]; j++) {
                assignment.assignShard(i, shardIndex++);
            }
        }

        return assignment;
    }

    // ==================== 节点选择 ====================

    private List<ExecutorNode> getOnlineNodes(Long appId) {
        return nodeService.listOnlineByAppId(appId);
    }

    /**
     * 根据策略选择节点：统一委托 RouterFactory，保证所有策略都走正确实现
     */
    private ExecutorNode selectNodeByStrategy(RouteStrategyEnum strategy, SchedulerTask task, List<ExecutorNode> nodes) {
        // 任务级别的 key：对于哈希/一致性哈希，同一个 taskId 永远落到同一节点
        String taskKey = String.valueOf(task.getTaskId());

        // CONSISTENT（旧枚举）和 CONSISTENT_HASH 都走一致性哈希实现
        RouteStrategyEnum resolved = strategy;
        if (resolved == RouteStrategyEnum.CONSISTENT) {
            resolved = RouteStrategyEnum.CONSISTENT_HASH;
        }

        // FAILOVER / LEAST_BUSY / ROUND_ROBIN / RANDOM / FIRST / CONSISTENT_HASH 都由 RouterFactory 提供实现
        return routerFactory.select(resolved.getCode(), nodes, taskKey);
    }

    // ==================== 执行器调用 ====================

    /**
     * 执行器调用结果（由 callExecutor 返回，调用方据此统一更新日志状态）。
     * <p>
     * 不再在 callExecutor 内部写日志，避免：
     * 1. 具体错误信息被外层的通用"执行失败"覆盖
     * 2. executorAddress 与 errorMsg/costMs 分散在两次 updateById 中，可能丢失
     */
    @lombok.Data
    private static class ExecutorCallResult {
        /** 是否业务成功（success=true 且非 blocked/timeout） */
        boolean success;
        /** 是否被阻塞策略拦截（此时不算失败，状态写 SKIPPED） */
        boolean blocked;
        /** 是否执行超时 */
        boolean timeout;
        /** 执行耗时（毫秒），从执行器响应取 */
        Long costMs;
        /** 成功时的业务结果 */
        String result;
        /** 失败/超时/阻塞时的具体错误信息，直接透传给用户 */
        String errorMsg;

        static ExecutorCallResult ok(String result, Long costMs) {
            ExecutorCallResult r = new ExecutorCallResult();
            r.success = true;
            r.result = result;
            r.costMs = costMs;
            return r;
        }

        static ExecutorCallResult blocked(String message, Long costMs) {
            ExecutorCallResult r = new ExecutorCallResult();
            r.blocked = true;
            r.errorMsg = message;
            r.costMs = costMs;
            return r;
        }

        static ExecutorCallResult timeout(String message, Long costMs) {
            ExecutorCallResult r = new ExecutorCallResult();
            r.timeout = true;
            r.errorMsg = message;
            r.costMs = costMs;
            return r;
        }

        static ExecutorCallResult failed(String message, Long costMs) {
            ExecutorCallResult r = new ExecutorCallResult();
            r.errorMsg = message;
            r.costMs = costMs;
            return r;
        }
    }

    private ExecutorCallResult callExecutor(SchedulerTask task, TaskExecutionParams params, ExecutorNode node)
            throws ExecutorUnavailableException {
        String url = buildExecutorUrl(node.getAddress());

        // 关键防御：确保 jobName 非空，执行器端用它从 JobRegistry 查找 @SparrowJob 方法
        String handlerName = task.getExecutorHandler();
        if (handlerName == null || handlerName.isEmpty()) {
            String msg = String.format("任务 executorHandler 为空，无法执行: taskId=%d, taskName=%s",
                    task.getTaskId(), task.getTaskName());
            log.error("[致命] {}", msg);
            return ExecutorCallResult.failed(msg, 0L);
        }

        Map<String, Object> requestBody = new HashMap<>();
        // taskId 显式转 String：执行器 RunRequest.taskId 为 String 类型，且大数字（>2^53）直接转 JSON 数字会精度丢失
        requestBody.put("taskId", String.valueOf(task.getTaskId()));
        // jobName: 执行器侧 @SparrowJob(name=...) 的 name，执行器据此从 JobRegistry 查找处理方法
        // 区别于 taskId（数据库主键，仅用于日志关联），jobName 才是执行器真正用来匹配任务的标识
        requestBody.put("jobName", handlerName);
        requestBody.put("logId", params.getLogId());
        requestBody.put("taskParam", params.getTaskParam() != null ? params.getTaskParam() : "");
        requestBody.put("shardIndex", params.getShardIndex() != null ? params.getShardIndex() : 0);
        requestBody.put("shardTotal", params.getShardTotal() != null ? params.getShardTotal() : 1);
        requestBody.put("timeout", task.getTimeoutSeconds() != null ? task.getTimeoutSeconds() : DEFAULT_TIMEOUT_SECONDS);
        requestBody.put("blockStrategy", task.getBlockStrategy());

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        HttpEntity<Map<String, Object>> requestEntity = new HttpEntity<>(requestBody, headers);

        try {
            log.info("[调度→执行器] 发送执行请求: url={}, taskId={}, jobName='{}', logId={}, shard={}/{}, blockStrategy={}",
                    url, task.getTaskId(), handlerName, params.getLogId(),
                    params.getShardIndex(), params.getShardTotal(), task.getBlockStrategy());

            ResponseEntity<Map> response = restTemplate.exchange(
                    url,
                    HttpMethod.POST,
                    requestEntity,
                    Map.class
            );

            if (response.getStatusCode().is2xxSuccessful()) {
                Map<String, Object> body = response.getBody();
                if (body == null) {
                    log.warn("Executor returned empty body: taskId={}, node={}", task.getTaskId(), node.getAddress());
                    return ExecutorCallResult.failed("执行器返回空响应", 0L);
                }

                Long costMs = body.get("costMs") != null ? ((Number) body.get("costMs")).longValue() : 0L;
                Boolean success = (Boolean) body.get("success");

                if (Boolean.TRUE.equals(success)) {
                    String result = body.get("result") != null ? String.valueOf(body.get("result")) : "执行成功";
                    return ExecutorCallResult.ok(result, costMs);
                }

                // 检查是否被阻塞策略拦截
                Boolean blocked = (Boolean) body.get("blocked");
                if (Boolean.TRUE.equals(blocked)) {
                    String msg = body.get("message") != null ? String.valueOf(body.get("message")) : "被阻塞策略拦截";
                    log.info("Executor blocked by strategy: taskId={}, message={}", task.getTaskId(), msg);
                    return ExecutorCallResult.blocked(msg, costMs);
                }

                // 检查是否超时
                Boolean timeout = (Boolean) body.get("timeout");
                if (Boolean.TRUE.equals(timeout)) {
                    String msg = body.get("message") != null ? String.valueOf(body.get("message")) : "执行超时";
                    log.warn("Executor timeout: taskId={}, message={}", task.getTaskId(), msg);
                    return ExecutorCallResult.timeout(msg, costMs);
                }

                // 普通业务失败：透传执行器给出的具体错误信息
                String errorMsg = body.get("message") != null ? String.valueOf(body.get("message")) : "执行失败";
                String errorType = body.get("errorType") != null ? String.valueOf(body.get("errorType")) : null;
                String fullError = errorMsg + (errorType != null ? " [" + errorType + "]" : "");
                log.warn("Executor returned failure: taskId={}, node={}, error={}",
                        task.getTaskId(), node.getAddress(), fullError);
                return ExecutorCallResult.failed(fullError, costMs);
            } else {
                throw new ExecutorUnavailableException("Executor returned status: " + response.getStatusCode());
            }

        } catch (RestClientException e) {
            throw new ExecutorUnavailableException("Executor unavailable: " + e.getMessage(), e);
        }
    }

    private String buildExecutorUrl(String address) {
        if (address.startsWith("http://") || address.startsWith("https://")) {
            return address + EXECUTOR_RUN_PATH;
        }
        return "http://" + address + EXECUTOR_RUN_PATH;
    }

    private void markNodeOffline(ExecutorNode node) {
        try {
            node.setStatus(NodeStatusEnum.OFFLINE.getCode());
            nodeService.updateById(node);
            log.info("Marked node offline: nodeId={}, address={}", node.getNodeId(), node.getAddress());
        } catch (Exception e) {
            log.error("Failed to mark node offline: nodeId={}", node.getNodeId(), e);
        }
    }

    // ==================== 日志管理 ====================

    private Long createExecutionLog(SchedulerTask task, TaskExecutionParams params) {
        SchedulerTaskLog log = new SchedulerTaskLog();
        log.setLogId(idGenerator.nextId());
        log.setTaskId(task.getTaskId());
        log.setTriggerTime(LocalDateTime.now());
        log.setStatus(0);
        log.setShardIndex(params.getShardIndex() != null ? params.getShardIndex() : 0);
        log.setShardTotal(params.getShardTotal() != null ? params.getShardTotal() : 1);

        logMapper.insert(log);
        return log.getLogId();
    }

    private void updateLogSuccess(Long logId, String executorAddress, long costMs) {
        SchedulerTaskLog taskLog = new SchedulerTaskLog();
        taskLog.setLogId(logId);
        taskLog.setExecutorAddress(executorAddress);
        taskLog.setFinishTime(LocalDateTime.now());
        taskLog.setCostMs(costMs);
        taskLog.setStatus(1);
        taskLog.setResult("执行成功");

        logMapper.updateById(taskLog);
    }

    public void updateLogFailed(Long logId, String executorAddress, String errorMsg) {
        SchedulerTaskLog taskLog = new SchedulerTaskLog();
        taskLog.setLogId(logId);
        taskLog.setExecutorAddress(executorAddress);
        LocalDateTime finishTime = LocalDateTime.now();
        taskLog.setFinishTime(finishTime);
        taskLog.setStatus(2);
        taskLog.setErrorMsg(errorMsg);
        // 失败路径同样写入耗时，避免执行日志耗时列长期为空
        fillCostMsIfAbsent(taskLog, logId, finishTime);

        logMapper.updateById(taskLog);
    }

    public void updateLogByCallback(Long logId, Integer status, Long costMs, String result, String errorMsg) {
        SchedulerTaskLog taskLog = new SchedulerTaskLog();
        taskLog.setLogId(logId);
        LocalDateTime finishTime = LocalDateTime.now();
        taskLog.setFinishTime(finishTime);
        taskLog.setCostMs(costMs);
        taskLog.setStatus(status);
        taskLog.setResult(result);
        taskLog.setErrorMsg(errorMsg);
        if (costMs == null) {
            fillCostMsIfAbsent(taskLog, logId, finishTime);
        }

        logMapper.updateById(taskLog);
        log.debug("Log updated by callback: logId={}, status={}", logId, status);
    }

    /**
     * 若未提供耗时，则按「完成时间 - 触发时间」回算，避免日志耗时字段为空。
     */
    private void fillCostMsIfAbsent(SchedulerTaskLog taskLog, Long logId, LocalDateTime finishTime) {
        if (taskLog.getCostMs() != null || logId == null) {
            return;
        }
        // 兜底：先写 0，避免查不到原始日志时耗时列仍为 NULL
        taskLog.setCostMs(0L);
        try {
            SchedulerTaskLog origin = logMapper.selectById(logId);
            if (origin != null && origin.getTriggerTime() != null) {
                taskLog.setCostMs(Math.max(0L, Duration.between(origin.getTriggerTime(), finishTime).toMillis()));
            }
        } catch (Exception e) {
            log.warn("回算执行耗时失败: logId={}", logId, e);
        }
    }

    // ==================== 内部类 ====================

    /**
     * 分片分配结果
     */
    @lombok.Getter
    public static class ShardAssignment {

        /**
         * 每个节点负责的分片列表
         */
        private final List<List<Integer>> nodeShards;

        /**
         * 总分片数
         */
        private final int totalShards;

        public ShardAssignment(int nodeCount, int totalShards) {
            this.totalShards = totalShards;
            this.nodeShards = new ArrayList<>(nodeCount);
            for (int i = 0; i < nodeCount; i++) {
                this.nodeShards.add(new ArrayList<>());
            }
        }

        /**
         * 分配分片到指定节点
         */
        public void assignShard(int nodeIndex, int shardIndex) {
            if (nodeIndex >= 0 && nodeIndex < nodeShards.size()) {
                nodeShards.get(nodeIndex).add(shardIndex);
            }
        }

        /**
         * 获取指定节点的分片列表
         */
        public List<Integer> getNodeShards(int nodeIndex) {
            if (nodeIndex >= 0 && nodeIndex < nodeShards.size()) {
                return nodeShards.get(nodeIndex);
            }
            return Collections.emptyList();
        }
    }

    /**
     * 执行器不可达异常
     */
    private static class ExecutorUnavailableException extends Exception {
        public ExecutorUnavailableException(String message) {
            super(message);
        }

        public ExecutorUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * 任务执行参数
     */
    @lombok.Data
    @lombok.AllArgsConstructor
    @lombok.NoArgsConstructor
    public static class TaskExecutionParams {
        private Long logId;
        private String taskParam;
        private Integer shardIndex;
        private Integer shardTotal;
    }
}