package com.sparrow.scheduler.sdk.executor;

import com.sparrow.scheduler.sdk.config.SchedulerExecutorProperties;
import com.sparrow.scheduler.sdk.config.SparrowJobInfo;
import com.sparrow.scheduler.sdk.registry.JobRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.*;

/**
 * 任务执行处理器
 * <p>
 * 负责反射调用业务方法，支持：
 * <ul>
 *   <li>超时控制：使用 Future + 线程池实现，超时后主动中断执行线程</li>
 *   <li>阻塞策略：支持单机串行、丢弃后续、覆盖之前、并行执行</li>
 *   <li>异常分类：区分业务异常和系统异常，便于调度中心重试决策</li>
 * </ul>
 *
 * @author Sparrow Scheduler Team
 * @version 2.0.0
 */
@Slf4j
@Component
public class JobExecutor {

    private final JobRegistry jobRegistry;
    private final SchedulerExecutorProperties properties;

    /**
     * 任务执行线程池
     */
    private final ThreadPoolExecutor jobExecutor;

    /**
     * 任务执行上下文：jobName -> ExecutionContext
     * 用于阻塞策略管理
     */
    private final Map<String, ExecutionContext> executionContextMap = new ConcurrentHashMap<>();

    /**
     * 构造函数，初始化线程池
     */
    public JobExecutor(JobRegistry jobRegistry, SchedulerExecutorProperties properties) {
        this.jobRegistry = jobRegistry;
        this.properties = properties;
        this.jobExecutor = new ThreadPoolExecutor(
                properties.getCorePoolSize(),
                properties.getMaxPoolSize(),
                properties.getKeepAliveTime(),
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(properties.getQueueCapacity()),
                r -> {
                    Thread t = new Thread(r, "sparrow-job-executor");
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.CallerRunsPolicy()
        );
        log.info("[任务执行器] 线程池初始化: core={}, max={}, queue={}",
                properties.getCorePoolSize(), properties.getMaxPoolSize(), properties.getQueueCapacity());
    }

    /**
     * 执行任务（同步，带超时和阻塞策略）
     *
     * @param jobName        任务名称
     * @param param          任务参数
     * @param shardIndex     分片索引
     * @param shardTotal     总分片数
     * @param timeoutSec     超时时间（秒）
     * @return 执行结果
     */
    public ExecutionResult execute(String jobName, String param, Integer shardIndex,
                                    Integer shardTotal, Integer timeoutSec) {
        return execute(jobName, param, shardIndex, shardTotal, timeoutSec, null);
    }

    /**
     * 执行任务（同步，带超时、阻塞策略）
     *
     * @param jobName        任务名称
     * @param param          任务参数
     * @param shardIndex     分片索引
     * @param shardTotal     总分片数
     * @param timeoutSec     超时时间（秒）
     * @param blockStrategy  阻塞策略（SERIAL/DISCARD/COVERAGE/PARALLEL）
     * @return 执行结果
     */
    public ExecutionResult execute(String jobName, String param, Integer shardIndex,
                                    Integer shardTotal, Integer timeoutSec, String blockStrategy) {
        SparrowJobInfo jobInfo = jobRegistry.getJob(jobName);

        if (jobInfo == null) {
            log.error("[任务执行] 任务不存在: name={}", jobName);
            return ExecutionResult.fail("任务不存在: " + jobName, null, ExecutionResult.ErrorType.SYSTEM);
        }

        if (!jobInfo.isEnabled()) {
            log.warn("[任务执行] 任务已禁用: name={}", jobName);
            return ExecutionResult.fail("任务已禁用: " + jobName, null, ExecutionResult.ErrorType.SYSTEM);
        }

        // 检查阻塞策略
        if (blockStrategy != null) {
            BlockCheckResult blockResult = checkBlockStrategy(jobName, blockStrategy);
            if (!blockResult.allowed) {
                log.info("[任务执行] 被阻塞策略拦截: jobName={}, strategy={}, reason={}", 
                        jobName, blockStrategy, blockResult.reason);
                return ExecutionResult.blocked(blockResult.reason);
            }
        }

        // 提交到线程池执行
        final ExecutionContext[] contextHolder = new ExecutionContext[1];
        Future<ExecutionResult> future = jobExecutor.submit(() -> {
            // 设置执行上下文（用于覆盖策略中断）
            contextHolder[0] = new ExecutionContext(null, Thread.currentThread());
            executionContextMap.put(jobName, contextHolder[0]);

            try {
                return doExecute(jobInfo, param, shardIndex, shardTotal);
            } finally {
                executionContextMap.remove(jobName);
            }
        });

        // 回填future引用到上下文
        if (contextHolder[0] != null) {
            contextHolder[0].future = future;
        }

        try {
            int timeoutValue = timeoutSec != null ? timeoutSec : properties.getDefaultTimeout();
            ExecutionResult result = future.get(timeoutValue, TimeUnit.SECONDS);
            return result;
        } catch (TimeoutException e) {
            // 超时中断
            future.cancel(true);
            String msg = "执行超时(" + (timeoutSec != null ? timeoutSec : properties.getDefaultTimeout()) + "秒)";
            log.error("[任务执行] 执行超时: name={}, timeout={}s", jobName, timeoutSec);
            return ExecutionResult.timeout(msg, timeoutSec != null ? timeoutSec : properties.getDefaultTimeout());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ExecutionResult.fail("执行被中断", e, ExecutionResult.ErrorType.SYSTEM);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            log.error("[任务执行] 执行异常: name={}", jobName, cause);
            ExecutionResult.ErrorType errorType = classifyException(cause);
            return ExecutionResult.fail(
                    cause != null ? cause.getMessage() : e.getMessage(), 
                    cause, errorType);
        }
    }

    /**
     * 执行任务（异步）
     */
    public Future<ExecutionResult> executeAsync(String jobName, String param,
                                                  Integer shardIndex, Integer shardTotal,
                                                  Integer timeoutSec) {
        return jobExecutor.submit(() -> execute(jobName, param, shardIndex, shardTotal, timeoutSec));
    }

    /**
     * 检查阻塞策略
     */
    private BlockCheckResult checkBlockStrategy(String jobName, String blockStrategy) {
        ExecutionContext context = executionContextMap.get(jobName);
        
        // 没有正在执行的上下文，允许执行
        if (context == null || context.getFuture() == null || context.getFuture().isDone()) {
            return BlockCheckResult.allow();
        }

        // 上次执行未完成
        switch (blockStrategy) {
            case "SERIAL":
                return BlockCheckResult.skip("单机串行：上次执行未完成，本次跳过");
            case "DISCARD":
                return BlockCheckResult.discard("丢弃后续：上次执行未完成，本次丢弃");
            case "COVERAGE":
                // 中断上次执行
                try {
                    context.getFuture().cancel(true);
                    if (context.getThread() != null) {
                        context.getThread().interrupt();
                    }
                    log.info("[任务执行] 覆盖策略-中断上次执行: jobName={}", jobName);
                } catch (Exception e) {
                    log.warn("[任务执行] 中断上次执行异常: jobName={}", jobName, e);
                }
                executionContextMap.remove(jobName);
                return BlockCheckResult.allow();
            case "PARALLEL":
            default:
                return BlockCheckResult.allow();
        }
    }

    /**
     * 实际执行逻辑
     */
    private ExecutionResult doExecute(SparrowJobInfo jobInfo, String param,
                                       Integer shardIndex, Integer shardTotal) {
        long startTime = System.currentTimeMillis();
        Method method = jobInfo.getMethod();
        Object bean = jobInfo.getBean();
        int paramCount = jobInfo.getParameterCount();

        try {
            method.setAccessible(true);
            Object result;

            // 根据参数数量调用不同的方法签名
            switch (paramCount) {
                case 0:
                    result = method.invoke(bean);
                    break;
                case 1:
                    result = method.invoke(bean, param != null ? param : "");
                    break;
                case 2:
                    result = method.invoke(bean,
                            param != null ? param : "",
                            shardIndex != null ? shardIndex : 0);
                    break;
                case 3:
                    result = method.invoke(bean,
                            param != null ? param : "",
                            shardIndex != null ? shardIndex : 0,
                            shardTotal != null ? shardTotal : 1);
                    break;
                default:
                    return ExecutionResult.fail("不支持的参数数量: " + paramCount, null, ExecutionResult.ErrorType.SYSTEM);
            }

            long costMs = System.currentTimeMillis() - startTime;
            String resultStr = result != null ? result.toString() : "";

            log.info("[任务执行] 执行成功: name={}, costMs={}, result={}",
                    jobInfo.getName(), costMs, resultStr);

            return ExecutionResult.success(resultStr, costMs);

        } catch (InvocationTargetException e) {
            long costMs = System.currentTimeMillis() - startTime;
            Throwable cause = e.getCause();
            String errorMsg = cause != null ? cause.getMessage() : e.getMessage();

            log.error("[任务执行] 执行失败: name={}, costMs={}, error={}",
                    jobInfo.getName(), costMs, errorMsg, cause);

            ExecutionResult.ErrorType errorType = classifyException(cause);
            return ExecutionResult.fail(errorMsg, cause, errorType);

        } catch (IllegalAccessException e) {
            long costMs = System.currentTimeMillis() - startTime;
            log.error("[任务执行] 访问异常: name={}", jobInfo.getName(), e);
            return ExecutionResult.fail("方法访问异常: " + e.getMessage(), e, ExecutionResult.ErrorType.SYSTEM);

        } catch (IllegalArgumentException e) {
            long costMs = System.currentTimeMillis() - startTime;
            log.error("[任务执行] 参数异常: name={}", jobInfo.getName(), e);
            return ExecutionResult.fail("参数异常: " + e.getMessage(), e, ExecutionResult.ErrorType.SYSTEM);
        }
    }

    /**
     * 异常分类：区分业务异常和系统异常
     */
    private ExecutionResult.ErrorType classifyException(Throwable exception) {
        if (exception == null) {
            return ExecutionResult.ErrorType.UNKNOWN;
        }

        String exceptionName = exception.getClass().getName();

        // 系统异常
        if (exceptionName.contains("TimeoutException")
                || exceptionName.contains("InterruptedException")
                || exceptionName.contains("ConnectException")
                || exceptionName.contains("SocketTimeoutException")
                || exceptionName.contains("RejectedExecutionException")
                || exception instanceof OutOfMemoryError
                || exception instanceof StackOverflowError) {
            return ExecutionResult.ErrorType.SYSTEM;
        }

        // 默认为业务异常
        return ExecutionResult.ErrorType.BUSINESS;
    }

    /**
     * 关闭线程池
     */
    public void shutdown() {
        // 中断所有正在执行的任务
        for (ExecutionContext context : executionContextMap.values()) {
            try {
                if (context.getFuture() != null) {
                    context.getFuture().cancel(true);
                }
            } catch (Exception e) {
                log.warn("[任务执行器] 关闭时中断任务异常", e);
            }
        }
        executionContextMap.clear();

        jobExecutor.shutdown();
        try {
            if (!jobExecutor.awaitTermination(10, TimeUnit.SECONDS)) {
                jobExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            jobExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
        log.info("[任务执行器] 线程池已关闭");
    }

    // ==================== 内部类 ====================

    /**
     * 执行上下文
     */
    private static class ExecutionContext {
        private volatile Future<?> future;
        private final Thread thread;

        public ExecutionContext(Future<?> future, Thread thread) {
            this.future = future;
            this.thread = thread;
        }

        public Future<?> getFuture() {
            return future;
        }

        public Thread getThread() {
            return thread;
        }
    }

    /**
     * 阻塞检查结果
     */
    private static class BlockCheckResult {
        final boolean allowed;
        final String reason;

        private BlockCheckResult(boolean allowed, String reason) {
            this.allowed = allowed;
            this.reason = reason;
        }

        static BlockCheckResult allow() {
            return new BlockCheckResult(true, null);
        }

        static BlockCheckResult skip(String reason) {
            return new BlockCheckResult(false, reason);
        }

        static BlockCheckResult discard(String reason) {
            return new BlockCheckResult(false, reason);
        }
    }
}
