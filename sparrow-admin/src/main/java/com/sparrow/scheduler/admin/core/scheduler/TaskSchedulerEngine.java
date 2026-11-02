package com.sparrow.scheduler.admin.core.scheduler;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sparrow.scheduler.admin.core.router.RouterFactory;
import com.sparrow.scheduler.admin.core.scheduler.TaskExecutorRouter.TaskExecutionParams;
import com.sparrow.scheduler.admin.core.wheel.PersistentTimeWheel;
import com.sparrow.scheduler.admin.entity.ExecutorNode;
import com.sparrow.scheduler.admin.entity.IdempotentRecord;
import com.sparrow.scheduler.admin.entity.SchedulerTask;
import com.sparrow.scheduler.admin.entity.SchedulerTaskLog;
import com.sparrow.scheduler.admin.enums.NodeStatusEnum;
import com.sparrow.scheduler.admin.enums.RouteStrategyEnum;
import com.sparrow.scheduler.admin.enums.TaskStatusEnum;
import com.sparrow.scheduler.admin.enums.TaskTypeEnum;
import com.sparrow.scheduler.admin.mapper.IdempotentRecordMapper;
import com.sparrow.scheduler.admin.mapper.SchedulerTaskMapper;
import com.sparrow.scheduler.admin.service.ExecutorNodeService;
import com.sparrow.scheduler.admin.service.SchedulerTaskLogService;
import com.sparrow.scheduler.common.monitor.MetricsManager;
import com.sparrow.scheduler.common.util.CronUtil;
import com.sparrow.scheduler.common.util.RedisDistributedLock;
import com.sparrow.scheduler.common.util.SnowflakeIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 任务调度引擎核心类（分布式集群版）
 * <p>
 * 负责管理定时任务的生命周期，支持分布式集群调度：
 * <ul>
 *   <li>项目启动时从数据库加载运行中任务</li>
 *   <li>解析Cron表达式计算下次执行时间</li>
 *   <li>将任务注册到持久化时间轮</li>
 *   <li>分布式锁保证同一任务仅一个节点触发</li>
 *   <li>幂等校验防止重复执行</li>
 *   <li>调度误差统计与监控</li>
 *   <li>支持任务增删改、启停操作的动态更新</li>
 *   <li>任务执行完成后自动重新计算下次执行时间</li>
 *   <li>支持一次性任务（执行后自动停止）</li>
 * </ul>
 *
 * @author Sparrow Scheduler Team
 * @version 2.0.0
 */
@Slf4j
@Component
public class TaskSchedulerEngine {

    // ==================== 常量定义 ====================

    /**
     * 分布式锁Key前缀
     */
    private static final String LOCK_KEY_PREFIX = "sparrow:scheduler:lock:";

    /**
     * 幂等校验Key前缀
     */
    private static final String IDEMPOTENT_KEY_PREFIX = "sparrow:scheduler:idempotent:";

    /**
     * 最小锁过期时间（毫秒）：10秒
     */
    private static final long MIN_LOCK_EXPIRE_MS = 10_000L;

    /**
     * 幂等Key过期时间（毫秒）：1小时
     */
    private static final long IDEMPOTENT_EXPIRE_MS = 3_600_000L;

    // ==================== 成员变量 ====================

    /**
     * 调度任务映射表：taskId -> ScheduledTaskInfo
     */
    private final Map<Long, ScheduledTaskInfo> scheduledTasks = new ConcurrentHashMap<>();

    /**
     * 时间轮任务ID映射：taskId -> wheelTaskId
     */
    private final Map<Long, Long> wheelTaskIdMap = new ConcurrentHashMap<>();

    /**
     * 持久化时间轮
     */
    private final PersistentTimeWheel timeWheel;

    /**
     * 任务Mapper
     */
    private final SchedulerTaskMapper taskMapper;

    /**
     * 任务日志服务
     */
    private final SchedulerTaskLogService taskLogService;

    /**
     * 分布式锁
     */
    private final RedisDistributedLock distributedLock;

    /**
     * Redis模板
     */
    private final StringRedisTemplate redisTemplate;

    /**
     * 任务缓存管理器（优化点：热点任务缓存）
     */
    private final TaskCacheManager taskCacheManager;

    /**
     * 执行器节点服务（模拟执行时获取在线节点做路由决策）
     */
    private final ExecutorNodeService executorNodeService;

    /**
     * 路由策略工厂（模拟执行时按任务路由策略计算选中节点）
     */
    private final RouterFactory routerFactory;

    /**
     * 真实任务执行路由器（回调业务执行器）
     */
    private final TaskExecutorRouter taskExecutorRouter;

    /**
     * Spring 环境（用于判断 active profile）
     */
    private final Environment environment;

    /**
     * DB 幂等去重记录 Mapper（Redis 不可用时的兜底）
     */
    private final IdempotentRecordMapper idempotentRecordMapper;

    /**
     * 雪花ID生成器（幂等记录主键）
     */
    private final SnowflakeIdGenerator idGenerator;

    /**
     * 运行中任务数量（用于指标同步）
     */
    private final AtomicLong runningTaskCount = new AtomicLong(0);

    /**
     * 是否初始化完成
     */
    private volatile boolean initialized = false;

    /**
     * 分批加载每页大小
     */
    private static final int LOAD_BATCH_SIZE = 500;

    // ==================== 构造函数 ====================

    /**
     * 创建调度引擎（分布式集群版）
     *
     * @param timeWheel        持久化时间轮
     * @param taskMapper       任务Mapper
     * @param taskLogService   任务日志服务
     * @param distributedLock     分布式锁
     * @param redisTemplate       Redis模板
     * @param taskCacheManager    任务缓存管理器
     * @param executorNodeService 执行器节点服务
     * @param routerFactory       路由策略工厂
     * @param taskExecutorRouter  任务执行路由器（真实回调执行器）
     * @param environment         Spring环境
     */
    public TaskSchedulerEngine(PersistentTimeWheel timeWheel,
                               SchedulerTaskMapper taskMapper,
                               SchedulerTaskLogService taskLogService,
                               RedisDistributedLock distributedLock,
                               StringRedisTemplate redisTemplate,
                               TaskCacheManager taskCacheManager,
                               ExecutorNodeService executorNodeService,
                               RouterFactory routerFactory,
                               TaskExecutorRouter taskExecutorRouter,
                               Environment environment,
                               IdempotentRecordMapper idempotentRecordMapper,
                               SnowflakeIdGenerator idGenerator) {
        this.timeWheel = timeWheel;
        this.taskMapper = taskMapper;
        this.taskLogService = taskLogService;
        this.distributedLock = distributedLock;
        this.redisTemplate = redisTemplate;
        this.taskCacheManager = taskCacheManager;
        this.executorNodeService = executorNodeService;
        this.routerFactory = routerFactory;
        this.taskExecutorRouter = taskExecutorRouter;
        this.environment = environment;
        this.idempotentRecordMapper = idempotentRecordMapper;
        this.idGenerator = idGenerator;
    }

    /**
     * 判断当前是否为 demo 模拟执行环境
     * 仅在 spring.profiles.active 包含 "demo" 时才走模拟路径
     */
    private boolean isDemoProfile() {
        String[] profiles = environment.getActiveProfiles();
        if (profiles == null || profiles.length == 0) {
            return false;
        }
        for (String p : profiles) {
            if ("demo".equalsIgnoreCase(p)) {
                return true;
            }
        }
        return false;
    }

    // ==================== 生命周期管理 ====================

    /**
     * 初始化：项目启动时加载所有运行中任务
     * <p>
     * 优化点：分批加载，避免大查询导致内存峰值和启动缓慢
     */
    @PostConstruct
    public void init() {
        log.info("TaskSchedulerEngine initializing (cluster mode)...");

        // 1. 确保时间轮已启动
        if (!timeWheel.isRunning()) {
            timeWheel.start();
        }

        // 2. 优化：分批加载运行中任务，避免一次性大查询
        int successCount = 0;
        int skipCount = 0;
        int failCount = 0;
        int totalCount = 0;
        int pageNum = 1;

        while (true) {
            // 使用 MyBatis-Plus 分页查询
            com.baomidou.mybatisplus.extension.plugins.pagination.Page<SchedulerTask> page =
                    new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(pageNum, LOAD_BATCH_SIZE);
            LambdaQueryWrapper<SchedulerTask> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(SchedulerTask::getStatus, TaskStatusEnum.RUNNING.getCode());
            wrapper.orderByAsc(SchedulerTask::getTaskId);

            com.baomidou.mybatisplus.extension.plugins.pagination.Page<SchedulerTask> result = taskMapper.selectPage(page, wrapper);
            List<SchedulerTask> batch = result.getRecords();

            if (batch == null || batch.isEmpty()) {
                break;
            }

            // 优化：预热缓存
            taskCacheManager.putAll(batch);

            // 逐个注册到时间轮
            for (SchedulerTask task : batch) {
                try {
                    boolean result2 = registerTask(task);
                    if (result2) {
                        successCount++;
                    } else {
                        skipCount++;
                    }
                } catch (Exception e) {
                    failCount++;
                    log.error("Failed to register task: taskId={}, error={}", task.getTaskId(), e.getMessage(), e);
                }
            }

            totalCount += batch.size();
            log.info("Loaded batch {}: {} tasks (total loaded: {})", pageNum, batch.size(), totalCount);

            // 不足一页，说明已加载完毕
            if (batch.size() < LOAD_BATCH_SIZE) {
                break;
            }
            pageNum++;
        }

        log.info("Found {} running tasks to schedule (loaded in {} batches)", totalCount, pageNum);

        // 3. 更新运行中任务数量指标
        updateRunningTaskCount();

        initialized = true;
        log.info("TaskSchedulerEngine initialized (cluster mode): success={}, skip={}, fail={}, cacheStats={}",
                successCount, skipCount, failCount, taskCacheManager.getStats());
    }

    /**
     * 销毁：移除所有调度任务
     */
    @PreDestroy
    public void destroy() {
        log.info("TaskSchedulerEngine destroying...");
        scheduledTasks.keySet().forEach(this::removeTaskFromScheduler);
        scheduledTasks.clear();
        wheelTaskIdMap.clear();
        log.info("TaskSchedulerEngine destroyed");
    }

    // ==================== 任务注册 ====================

    /**
     * 注册任务到时间轮
     * <p>
     * 优化点：注册时同步更新缓存
     *
     * @param task 调度任务
     * @return 是否注册成功
     */
    public boolean registerTask(SchedulerTask task) {
        if (task == null || task.getTaskId() == null) {
            log.warn("Cannot register null task or task without ID");
            return false;
        }

        // 1. 校验任务合法性
        if (!validateTask(task)) {
            return false;
        }

        // 2. 如果已存在，先移除旧任务
        if (scheduledTasks.containsKey(task.getTaskId())) {
            removeTaskFromScheduler(task.getTaskId());
        }

        // 3. 计算下次执行时间
        Date nextExecTime = calculateNextExecutionTime(task);
        if (nextExecTime == null) {
            log.warn("Cannot calculate next execution time for task: taskId={}", task.getTaskId());
            return false;
        }

        // 4. 计算延迟毫秒数
        long delayMs = nextExecTime.getTime() - System.currentTimeMillis();
        if (delayMs < 0) {
            delayMs = 0;
        }

        // 5. 创建调度任务信息
        ScheduledTaskInfo taskInfo = new ScheduledTaskInfo(task, nextExecTime);
        scheduledTasks.put(task.getTaskId(), taskInfo);

        // 优化：同步更新缓存
        taskCacheManager.putTask(task);

        // 6. 添加到时间轮，传递预期触发时间用于误差统计
        long wheelTaskId = timeWheel.addTask(delayMs,
                () -> executeScheduledTaskWithLock(task.getTaskId(), nextExecTime.getTime()));
        wheelTaskIdMap.put(task.getTaskId(), wheelTaskId);

        log.info("Task registered: taskId={}, taskName={}, nextExecTime={}, delayMs={}",
                task.getTaskId(), task.getTaskName(), nextExecTime, delayMs);

        return true;
    }

    /**
     * 批量注册任务
     */
    public int batchRegisterTasks(List<SchedulerTask> tasks) {
        if (tasks == null || tasks.isEmpty()) {
            return 0;
        }

        int successCount = 0;
        for (SchedulerTask task : tasks) {
            if (registerTask(task)) {
                successCount++;
            }
        }

        updateRunningTaskCount();
        return successCount;
    }

    // ==================== 手动立即执行 ====================

    /**
     * 手动立即执行一次任务（不影响已注册的定时调度）
     * <p>
     * 用于前端"执行"按钮：直接调用执行逻辑并写入执行日志，
     * 不走时间轮注册（registerTask 会等到下次 Cron 触发时间才执行）。
     * 必须从数据库读取最新任务配置，确保编辑后的路由策略立即生效。
     *
     * @param taskId 任务ID
     * @return 是否执行成功
     */
    public boolean triggerOnceImmediately(Long taskId) {
        SchedulerTask task = taskMapper.selectById(taskId);
        if (task == null) {
            log.warn("Task not found for immediate execution: taskId={}", taskId);
            return false;
        }
        try {
            log.info("Manual immediate execution: taskId={}, taskName={}, strategy={}",
                    task.getTaskId(), task.getTaskName(), task.getRouteStrategy());
            executeTaskInternal(task, System.currentTimeMillis());
            MetricsManager.recordTaskTrigger(task.getTaskType(), "success");
            return true;
        } catch (Exception e) {
            log.error("Manual immediate execution failed: taskId={}, error={}",
                    taskId, e.getMessage(), e);
            MetricsManager.recordTaskTrigger(task.getTaskType(), "fail");
            return false;
        }
    }

    // ==================== 分布式锁调度执行 ====================

    /**
     * 执行调度任务（带幂等校验）
     * 时间轮触发回调入口
     * <p>
     * 注意：当前为单节点部署，移除分布式锁逻辑（RedisDistributedLock 的 lockValue 生成
     * 与 unlock 不匹配，会导致锁无法释放、后续触发全部被跳过）。
     * 幂等校验仍保留，防止时间轮重复触发同一时间点。
     *
     * @param taskId            任务ID
     * @param expectedTriggerTime 预期触发时间戳
     */
    private void executeScheduledTaskWithLock(Long taskId, long expectedTriggerTime) {
        ScheduledTaskInfo taskInfo = scheduledTasks.get(taskId);
        if (taskInfo == null) {
            log.warn("Task not found in scheduler: taskId={}", taskId);
            return;
        }

        SchedulerTask task = taskInfo.getTask();
        long actualTriggerTime = System.currentTimeMillis();

        // ---- Trace ID 初始化（优先复用任务自身的 traceId，没有则为本次调度生成新ID） ----
        String traceId = task.getTraceId();
        if (traceId == null || traceId.isBlank()) {
            traceId = java.util.UUID.randomUUID().toString().replace("-", "");
        }
        org.slf4j.MDC.put("traceId", traceId);

        // ---- 分布式锁：防止集群多节点重复触发同一任务 ----
        String lockName = "scheduler:task:" + taskId;
        final long LOCK_WAIT_MS = 0L;       // 不等待，快速失败
        final long LOCK_LEASE_MS = 30_000L; // 锁持有最大 30 秒
        boolean locked = false;
        try {
            locked = distributedLock.tryLock(lockName, LOCK_WAIT_MS, LOCK_LEASE_MS);
            if (!locked) {
                log.warn("[分布式锁] 任务触发已被其他节点占有，跳过: taskId={}", taskId);
                rescheduleAfterExecution(task, taskInfo);
                return;
            }

            // 1. 计算调度误差并记录指标
            long triggerErrorMs = actualTriggerTime - expectedTriggerTime;
            MetricsManager.recordSchedulerError(Math.max(0, triggerErrorMs));

            // 2. 幂等校验：检查是否已执行过该时间点的调度
            if (!checkIdempotent(taskId, expectedTriggerTime)) {
                log.debug("Task already triggered (idempotent check): taskId={}, triggerTime={}",
                        taskId, expectedTriggerTime);
                // 即使幂等跳过，也需要重新调度下次执行
                rescheduleAfterExecution(task, taskInfo);
                return;
            }

            // 3. 直接执行任务（单节点无需分布式锁）
            try {
                executeTaskInternal(task, actualTriggerTime);
                MetricsManager.recordTaskTrigger(task.getTaskType(), "success");
            } catch (Exception e) {
                log.error("Task execution failed: taskId={}, error={}", taskId, e.getMessage(), e);
                MetricsManager.recordTaskTrigger(task.getTaskType(), "fail");
            }

            // 4. 重新调度下次执行
            rescheduleAfterExecution(task, taskInfo);
        } finally {
            if (locked) {
                distributedLock.unlock(lockName);
            }
            org.slf4j.MDC.remove("traceId");
        }
    }

    /**
     * 执行任务内部逻辑
     * <p>
     * 仅在 demo profile 下走模拟执行占位（写日志不真回调），
     * 其他所有 profile（dev/prod 等）均注入 TaskExecutorRouter，
     * 按任务路由策略真实 HTTP 调用业务执行器。
     */
    private void executeTaskInternal(SchedulerTask task, long triggerTime) {
        // ---------- demo 模拟执行分支 ----------
        if (isDemoProfile()) {
            doSimulatedExecution(task, triggerTime);
            return;
        }
        // ---------- 真实执行：调用 TaskExecutorRouter ----------
        log.info("[真实执行] 调度任务: taskId={}, taskName={}, executorAppId={}, routeStrategy={}, triggerTime={}",
                task.getTaskId(), task.getTaskName(), task.getExecutorAppId(), task.getRouteStrategy(), new Date(triggerTime));
        TaskExecutionParams params = new TaskExecutionParams(
                null,
                task.getTaskParam(),
                0,
                1
        );
        try {
            taskExecutorRouter.executeTask(task, params);
        } catch (Exception e) {
            log.error("[真实执行] 调度任务异常: taskId={}, error={}", task.getTaskId(), e.getMessage(), e);
        }
    }

    /**
     * demo profile 下的模拟执行（保留原逻辑用于开发演示、无执行器节点时的功能展示）
     */
    private void doSimulatedExecution(SchedulerTask task, long triggerTime) {
        long startTime = System.currentTimeMillis();
        LocalDateTime triggerDateTime = LocalDateTime.ofInstant(
                Instant.ofEpochMilli(triggerTime), ZoneId.systemDefault());

        RouteStrategyEnum strategy = RouteStrategyEnum.getByCode(task.getRouteStrategy());
        if (strategy == null) {
            strategy = RouteStrategyEnum.FIRST;
        }

        // 查询在线节点，便于按策略计算"选中的节点地址"（模拟执行阶段不真的调用执行器）
        List<ExecutorNode> onlineNodes = Collections.emptyList();
        if (task.getExecutorAppId() != null) {
            try {
                onlineNodes = executorNodeService.listOnlineByAppId(task.getExecutorAppId());
            } catch (Exception e) {
                log.warn("[模拟执行] 查询执行器节点失败, taskId={}, error={}", task.getTaskId(), e.getMessage());
            }
        }
        if (onlineNodes.isEmpty()) {
            log.warn("[模拟执行] 无在线执行器节点, taskId={}, appId={}, 使用占位地址写入日志",
                    task.getTaskId(), task.getExecutorAppId());
        }

        log.info("[模拟执行] Executing scheduled task: taskId={}, taskName={}, strategy={}, onlineNodes={}, triggerTime={}",
                task.getTaskId(), task.getTaskName(), strategy, onlineNodes.size(), new Date(triggerTime));

        // 模拟执行（demo 模式占位）
        simulateTaskExecution(task);

        long durationMs = System.currentTimeMillis() - startTime;
        MetricsManager.recordTaskExecution(
                String.valueOf(task.getTaskId()),
                String.valueOf(task.getExecutorAppId()),
                durationMs);

        // 根据策略写入执行日志（广播/分片会产生多条日志；单节点只写1条）
        if (strategy.isBroadcast()) {
            writeBroadcastLogs(task, triggerDateTime, durationMs, onlineNodes);
        } else if (strategy.isSharding()) {
            writeShardingLogs(task, triggerDateTime, durationMs, onlineNodes);
        } else {
            writeSingleNodeLog(task, triggerDateTime, durationMs, onlineNodes, strategy);
        }
    }

    // 单节点模式：根据路由策略选1个节点
    private void writeSingleNodeLog(SchedulerTask task, LocalDateTime triggerDateTime,
                                     long durationMs, List<ExecutorNode> onlineNodes,
                                     RouteStrategyEnum strategy) {
        String executorAddress;
        if (!onlineNodes.isEmpty()) {
            try {
                String strategyKey = (strategy == RouteStrategyEnum.CONSISTENT)
                        ? RouteStrategyEnum.CONSISTENT_HASH.getCode() : strategy.getCode();
                ExecutorNode selected = routerFactory.select(
                        strategyKey, onlineNodes, String.valueOf(task.getTaskId()));
                executorAddress = selected.getAddress();
            } catch (Exception e) {
                log.warn("[模拟执行] 路由失败, taskId={}, fallback first node, error={}",
                        task.getTaskId(), e.getMessage());
                executorAddress = onlineNodes.get(0).getAddress();
            }
        } else {
            executorAddress = "no-executor-available";
        }

        SchedulerTaskLog taskLog = buildMockLog(task, triggerDateTime, durationMs, executorAddress);
        taskLog.setShardIndex(0);
        taskLog.setShardTotal(1);
        taskLog.setResult("模拟执行成功 | 策略=" + strategy.getDesc() + " | 单节点路由");
        taskLogService.asyncSave(taskLog);
    }

    // 广播模式：每个在线节点1条日志
    private void writeBroadcastLogs(SchedulerTask task, LocalDateTime triggerDateTime,
                                     long durationMs, List<ExecutorNode> onlineNodes) {
        if (onlineNodes.isEmpty()) {
            SchedulerTaskLog taskLog = buildMockLog(task, triggerDateTime, durationMs, "no-executor-available");
            taskLog.setShardIndex(0);
            taskLog.setShardTotal(1);
            taskLog.setResult("模拟执行成功 | 策略=广播 | 无节点可广播");
            taskLogService.asyncSave(taskLog);
            return;
        }
        int nodeCount = onlineNodes.size();
        for (int i = 0; i < nodeCount; i++) {
            ExecutorNode node = onlineNodes.get(i);
            SchedulerTaskLog taskLog = buildMockLog(task, triggerDateTime, durationMs, node.getAddress());
            taskLog.setShardIndex(i);
            taskLog.setShardTotal(nodeCount);
            taskLog.setResult("模拟执行成功 | 策略=广播 | 节点 " + (i + 1) + "/" + nodeCount);
            taskLogService.asyncSave(taskLog);
        }
    }

    // 分片模式：默认每个节点1个分片；shardingCount 有配置时按配置分
    private void writeShardingLogs(SchedulerTask task, LocalDateTime triggerDateTime,
                                    long durationMs, List<ExecutorNode> onlineNodes) {
        int totalShards;
        if (task.getShardCount() != null && task.getShardCount() > 0) {
            totalShards = task.getShardCount();
        } else if (!onlineNodes.isEmpty()) {
            totalShards = onlineNodes.size();
        } else {
            totalShards = 1;
        }

        if (onlineNodes.isEmpty()) {
            for (int shard = 0; shard < totalShards; shard++) {
                SchedulerTaskLog taskLog = buildMockLog(task, triggerDateTime, durationMs, "no-executor-available");
                taskLog.setShardIndex(shard);
                taskLog.setShardTotal(totalShards);
                taskLog.setResult("模拟执行成功 | 策略=分片 | shard=" + shard + "/" + totalShards);
                taskLogService.asyncSave(taskLog);
            }
            return;
        }

        // 平均分配分片到各节点
        int nodeCount = onlineNodes.size();
        int shardsPerNodeBase = totalShards / nodeCount;
        int remainder = totalShards % nodeCount;
        int shardIndex = 0;
        for (int n = 0; n < nodeCount; n++) {
            int shardsForThisNode = shardsPerNodeBase + (n < remainder ? 1 : 0);
            ExecutorNode node = onlineNodes.get(n);
            for (int s = 0; s < shardsForThisNode; s++) {
                SchedulerTaskLog taskLog = buildMockLog(task, triggerDateTime, durationMs, node.getAddress());
                taskLog.setShardIndex(shardIndex);
                taskLog.setShardTotal(totalShards);
                taskLog.setResult("模拟执行成功 | 策略=分片 | 节点=" + (n + 1) + "/" + nodeCount
                        + " | shard=" + shardIndex + "/" + totalShards);
                taskLogService.asyncSave(taskLog);
                shardIndex++;
            }
        }
    }

    private SchedulerTaskLog buildMockLog(SchedulerTask task, LocalDateTime triggerDateTime,
                                           long durationMs, String executorAddress) {
        SchedulerTaskLog taskLog = new SchedulerTaskLog();
        taskLog.setTaskId(task.getTaskId());
        taskLog.setExecutorAddress(executorAddress);
        taskLog.setTriggerTime(triggerDateTime);
        taskLog.setFinishTime(LocalDateTime.now());
        taskLog.setCostMs(durationMs);
        taskLog.setStatus(1);
        taskLog.setRetryCount(0);
        taskLog.setIsRetry(false);
        return taskLog;
    }

    /**
     * 执行后重新调度
     */
    private void rescheduleAfterExecution(SchedulerTask task, ScheduledTaskInfo taskInfo) {
        // 检查是否为一次性任务
        if (isOneTimeTask(task)) {
            handleOneTimeTaskCompleted(task);
        } else {
            // 计算下次执行时间并重新注册
            rescheduleTask(task, taskInfo);
        }
    }

    // ==================== 幂等校验 ====================

    /**
     * 幂等校验：检查该任务在该触发时间点是否已执行
     *
     * @param taskId          任务ID
     * @param triggerTime     触发时间戳
     * @return true=可以执行，false=已执行过
     */
    private boolean checkIdempotent(Long taskId, long triggerTime) {
        String idempotentKey = buildIdempotentKey(taskId, triggerTime);

        try {
            // 使用SETNX实现幂等校验
            Boolean success = redisTemplate.opsForValue()
                    .setIfAbsent(idempotentKey, "1", IDEMPOTENT_EXPIRE_MS, TimeUnit.MILLISECONDS);

            if (success != null && success) {
                log.debug("Idempotent check passed: taskId={}, triggerTime={}", taskId, triggerTime);
                return true;
            } else {
                log.debug("Idempotent check failed (already executed): taskId={}, triggerTime={}",
                        taskId, triggerTime);
                return false;
            }
        } catch (Exception e) {
            // Redis 异常时，回退到 DB 幂等表兜底：唯一键 uk_task_fire_time
            log.warn("[幂等] Redis不可用，回退到DB幂等表: taskId={}, triggerTime={}, error={}",
                    taskId, triggerTime, e.getMessage());
            return fallbackDbIdempotent(taskId, triggerTime);
        }
    }

    /**
     * Redis 不可用时的 DB 幂等兜底
     * 成功插入=非重复（允许执行），唯一键冲突=重复（拒绝执行）
     */
    private boolean fallbackDbIdempotent(Long taskId, long triggerTime) {
        try {
            IdempotentRecord record = new IdempotentRecord();
            record.setId(idGenerator.nextId());
            record.setTaskId(taskId);
            record.setTriggerFireTime(triggerTime);
            record.setExecNode(currentNodeTag());
            record.setCreateTime(java.time.LocalDateTime.now());
            idempotentRecordMapper.insert(record);
            log.info("[幂等DB兜底] 首次执行, 已写幂等表: taskId={}, triggerTime={}", taskId, triggerTime);
            return true;
        } catch (org.springframework.dao.DuplicateKeyException dupKey) {
            log.warn("[幂等DB兜底] 唯一键冲突, 判定重复触发: taskId={}, triggerTime={}", taskId, triggerTime);
            return false;
        } catch (Exception ex) {
            // 极端情况：DB 也挂了（此时再放过任务，有重复风险但为了高可用继续放行，给出错误日志）
            log.error("[幂等DB兜底] 写幂等表失败，无法判定重复, 为了可用性放行执行: taskId={}, triggerTime={}",
                    taskId, triggerTime, ex);
            return true;
        }
    }

    /**
     * 执行节点标识（hostName/IP），写入幂等表便于事后排查
     */
    private String currentNodeTag() {
        try {
            java.net.InetAddress addr = java.net.InetAddress.getLocalHost();
            return addr.getHostName() + "/" + addr.getHostAddress();
        } catch (Exception ignore) {
            return "unknown";
        }
    }

    /**
     * 构建幂等Key
     */
    private String buildIdempotentKey(Long taskId, long triggerTime) {
        return IDEMPOTENT_KEY_PREFIX + taskId + ":" + triggerTime;
    }

    /**
     * 构建分布式锁Key
     */
    private String buildLockKey(Long taskId) {
        return LOCK_KEY_PREFIX + taskId;
    }

    /**
     * 计算锁过期时间
     * 策略：调度间隔的1/2，最短10秒
     */
    private long calculateLockExpireTime(SchedulerTask task) {
        long intervalMs = getTaskIntervalMs(task);
        long lockExpireMs = intervalMs / 2;
        return Math.max(lockExpireMs, MIN_LOCK_EXPIRE_MS);
    }

    /**
     * 获取任务调度间隔（毫秒）
     */
    private long getTaskIntervalMs(SchedulerTask task) {
        TaskTypeEnum taskType = TaskTypeEnum.getByCode(task.getTaskType());
        if (taskType == null) {
            return MIN_LOCK_EXPIRE_MS * 2;
        }

        switch (taskType) {
            case CRON:
                // Cron任务：估算最小间隔（简化处理，返回默认值）
                return 60_000L; // 默认1分钟
            case FIXED_RATE:
                // 固定频率：使用配置的间隔
                int intervalSeconds = task.getRetryInterval() != null ? task.getRetryInterval() : 60;
                return intervalSeconds * 1000L;
            case DELAY:
                // 延时任务：一次性，锁时间可以短一些
                return MIN_LOCK_EXPIRE_MS;
            default:
                return MIN_LOCK_EXPIRE_MS * 2;
        }
    }

    // ==================== 任务模拟执行 ====================

    /**
     * 模拟任务执行（占位实现）
     */
    private void simulateTaskExecution(SchedulerTask task) {
        log.debug("Task executed (simulated): taskId={}", task.getTaskId());
    }

    /**
     * 处理一次性任务执行完成
     */
    private void handleOneTimeTaskCompleted(SchedulerTask task) {
        log.info("One-time task completed: taskId={}, taskName={}",
                task.getTaskId(), task.getTaskName());

        // 从调度引擎中移除
        removeTaskFromScheduler(task.getTaskId());

        // 更新数据库状态为已停止
        task.setStatus(TaskStatusEnum.STOPPED.getCode());
        taskMapper.updateById(task);

        // 更新指标
        updateRunningTaskCount();
    }

    /**
     * 重新调度任务
     */
    private void rescheduleTask(SchedulerTask task, ScheduledTaskInfo taskInfo) {
        // 计算下次执行时间
        Date nextExecTime = calculateNextExecutionTime(task);
        if (nextExecTime == null) {
            log.warn("Cannot calculate next execution time, stopping task: taskId={}", task.getTaskId());
            handleOneTimeTaskCompleted(task);
            return;
        }

        // 如果下次执行时间已过期，跳过本次并计算下一次
        long delayMs = nextExecTime.getTime() - System.currentTimeMillis();
        int skipCount = 0;
        while (delayMs < 0 && skipCount < 100) { // 最多跳过100次
            nextExecTime = calculateNextExecutionTime(task, nextExecTime);
            if (nextExecTime == null) {
                log.warn("Cannot calculate future execution time, stopping task: taskId={}", task.getTaskId());
                handleOneTimeTaskCompleted(task);
                return;
            }
            delayMs = nextExecTime.getTime() - System.currentTimeMillis();
            skipCount++;
        }

        if (skipCount > 0) {
            log.debug("Skipped {} expired execution times for task: taskId={}", skipCount, task.getTaskId());
        }

        // 更新任务信息
        taskInfo.setNextExecutionTime(nextExecTime);
        taskInfo.setLastExecutionTime(new Date());

        // 重新添加到时间轮
        final Date finalNextExecTime = nextExecTime;
        long wheelTaskId = timeWheel.addTask(delayMs,
                () -> executeScheduledTaskWithLock(task.getTaskId(), finalNextExecTime.getTime()));
        wheelTaskIdMap.put(task.getTaskId(), wheelTaskId);

        log.debug("Task rescheduled: taskId={}, nextExecTime={}, delayMs={}",
                task.getTaskId(), nextExecTime, delayMs);
    }

    // ==================== 任务移除 ====================

    /**
     * 从调度引擎移除任务
     * <p>
     * 优化点：移除时同步失效缓存
     */
    public void removeTaskFromScheduler(Long taskId) {
        // 从时间轮中取消
        Long wheelTaskId = wheelTaskIdMap.remove(taskId);
        if (wheelTaskId != null) {
            timeWheel.cancelTask(wheelTaskId);
        }

        // 从调度映射中移除
        scheduledTasks.remove(taskId);

        // 优化：失效缓存
        taskCacheManager.invalidate(taskId);

        // 更新指标
        updateRunningTaskCount();

        log.info("Task removed from scheduler: taskId={}", taskId);
    }

    /**
     * 批量移除任务
     */
    public void batchRemoveTasks(List<Long> taskIds) {
        if (taskIds == null || taskIds.isEmpty()) {
            return;
        }
        for (Long taskId : taskIds) {
            removeTaskFromScheduler(taskId);
        }
    }

    // ==================== 任务更新 ====================

    /**
     * 更新任务配置
     */
    public boolean updateTaskInScheduler(SchedulerTask task) {
        if (task == null || task.getTaskId() == null) {
            return false;
        }

        if (!validateTask(task)) {
            removeTaskFromScheduler(task.getTaskId());
            return false;
        }

        if (scheduledTasks.containsKey(task.getTaskId())) {
            removeTaskFromScheduler(task.getTaskId());
        }

        if (TaskStatusEnum.RUNNING.getCode().equals(task.getStatus())) {
            return registerTask(task);
        }

        return true;
    }

    // ==================== 任务启停 ====================

    /**
     * 启动任务
     * <p>
     * 注意：必须从数据库读取最新任务配置（routeStrategy、cronExpression 等），
     * 不能使用缓存。因为用户可能在停止状态下编辑了任务配置，缓存中仍是旧值，
     * 若用旧值 updateById 会把 DB 中已更新的字段（如路由策略）覆盖回旧值。
     */
    public boolean startTask(Long taskId) {
        SchedulerTask task = taskMapper.selectById(taskId);
        if (task == null) {
            log.warn("Task not found: taskId={}", taskId);
            return false;
        }

        task.setStatus(TaskStatusEnum.RUNNING.getCode());
        int rows = taskMapper.updateById(task);
        if (rows > 0) {
            taskCacheManager.putTask(task);
            return registerTask(task);
        }
        return false;
    }

    /**
     * 停止任务
     * <p>
     * 注意：同样必须从数据库读取最新任务配置，避免陈旧缓存覆盖 DB 字段。
     */
    public boolean stopTask(Long taskId) {
        SchedulerTask task = taskMapper.selectById(taskId);
        if (task == null) {
            log.warn("Task not found: taskId={}", taskId);
            return false;
        }

        task.setStatus(TaskStatusEnum.STOPPED.getCode());
        int rows = taskMapper.updateById(task);
        if (rows > 0) {
            taskCacheManager.putTask(task);
            removeTaskFromScheduler(taskId);
            return true;
        }
        return false;
    }

    // ==================== 任务校验 ====================

    /**
     * 校验任务合法性
     */
    private boolean validateTask(SchedulerTask task) {
        // 校验任务类型
        TaskTypeEnum taskType = TaskTypeEnum.getByCode(task.getTaskType());
        if (taskType == null) {
            log.warn("Invalid task type: taskId={}, taskType={}", task.getTaskId(), task.getTaskType());
            return false;
        }

        // 校验Cron表达式（CRON类型任务）
        if (TaskTypeEnum.CRON.equals(taskType)) {
            if (task.getCronExpression() == null || task.getCronExpression().trim().isEmpty()) {
                log.warn("Cron expression is empty: taskId={}", task.getTaskId());
                return false;
            }

            if (!CronUtil.isValid(task.getCronExpression())) {
                log.warn("Invalid cron expression: taskId={}, cronExpression={}",
                        task.getTaskId(), task.getCronExpression());
                return false;
            }
        }

        // 校验执行器AppId
        if (task.getExecutorAppId() == null) {
            log.warn("Executor app ID is null: taskId={}", task.getTaskId());
            return false;
        }

        return true;
    }

    /**
     * 判断是否为一次性任务
     */
    private boolean isOneTimeTask(SchedulerTask task) {
        return TaskTypeEnum.DELAY.getCode().equals(task.getTaskType());
    }

    // ==================== 时间计算 ====================

    /**
     * 计算下次执行时间
     */
    private Date calculateNextExecutionTime(SchedulerTask task) {
        return calculateNextExecutionTime(task, new Date());
    }

    /**
     * 计算从指定时间开始的下次执行时间
     */
    private Date calculateNextExecutionTime(SchedulerTask task, Date fromTime) {
        TaskTypeEnum taskType = TaskTypeEnum.getByCode(task.getTaskType());
        if (taskType == null) {
            return null;
        }

        switch (taskType) {
            case CRON:
                return calculateCronNextTime(task.getCronExpression(), fromTime);
            case FIXED_RATE:
                return calculateFixedRateNextTime(task, fromTime);
            case DELAY:
                return calculateDelayNextTime(task);
            default:
                log.warn("Unsupported task type: {}", taskType);
                return null;
        }
    }

    /**
     * 计算Cron表达式的下次执行时间
     */
    private Date calculateCronNextTime(String cronExpression, Date fromTime) {
        Date nextTime = CronUtil.getNextTime(cronExpression, fromTime);
        if (nextTime == null) {
            log.warn("Failed to calculate cron next time: cronExpression={}", cronExpression);
        }
        return nextTime;
    }

    /**
     * 计算固定频率任务的下次执行时间
     */
    private Date calculateFixedRateNextTime(SchedulerTask task, Date fromTime) {
        int intervalSeconds = task.getRetryInterval() != null ? task.getRetryInterval() : 60;
        long intervalMs = intervalSeconds * 1000L;
        return new Date(fromTime.getTime() + intervalMs);
    }

    /**
     * 计算延时任务的执行时间
     */
    private Date calculateDelayNextTime(SchedulerTask task) {
        return new Date(System.currentTimeMillis() + 1000);
    }

    // ==================== 指标同步 ====================

    /**
     * 更新运行中任务数量指标
     */
    private void updateRunningTaskCount() {
        int count = scheduledTasks.size();
        runningTaskCount.set(count);
        MetricsManager.updateRunningTasks(count);
        log.debug("Running tasks count updated: {}", count);
    }

    // ==================== 状态查询 ====================

    public long getRunningTaskCount() {
        return runningTaskCount.get();
    }

    public Map<Long, ScheduledTaskInfo> getScheduledTasks() {
        return scheduledTasks;
    }

    public boolean isTaskScheduled(Long taskId) {
        return scheduledTasks.containsKey(taskId);
    }

    public boolean isInitialized() {
        return initialized;
    }

    // ==================== 内部类 ====================

    /**
     * 调度任务信息
     */
    @lombok.Data
    public static class ScheduledTaskInfo {

        private final SchedulerTask task;
        private Date nextExecutionTime;
        private Date lastExecutionTime;
        private final Date createTime;

        public ScheduledTaskInfo(SchedulerTask task, Date nextExecutionTime) {
            this.task = task;
            this.nextExecutionTime = nextExecutionTime;
            this.createTime = new Date();
        }
    }

    @Override
    public String toString() {
        return "TaskSchedulerEngine{" +
                "initialized=" + initialized +
                ", runningTasks=" + scheduledTasks.size() +
                ", clusterMode=true" +
                '}';
    }
}