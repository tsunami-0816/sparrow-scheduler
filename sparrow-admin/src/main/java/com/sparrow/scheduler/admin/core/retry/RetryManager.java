package com.sparrow.scheduler.admin.core.retry;

import com.sparrow.scheduler.admin.entity.SchedulerTask;
import com.sparrow.scheduler.admin.entity.SchedulerTaskLog;
import com.sparrow.scheduler.admin.enums.LogStatusEnum;
import com.sparrow.scheduler.admin.mapper.SchedulerTaskLogMapper;
import com.sparrow.scheduler.common.monitor.MetricsManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 失败重试管理器
 * <p>
 * 根据任务配置的重试策略，计算下次重试时间并调度重试。
 * 支持指数退避、区分业务异常和系统异常、超时重试等策略。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RetryManager {

    private final SchedulerTaskLogMapper logMapper;

    /**
     * 判断是否应该重试
     *
     * @param task        任务配置
     * @param log         执行日志
     * @param exception   异常（可为null）
     * @return 是否应该重试
     */
    public boolean shouldRetry(SchedulerTask task, SchedulerTaskLog taskLog, Throwable exception) {
        int maxRetry = task.getRetryCount() != null ? task.getRetryCount() : 0;
        if (maxRetry <= 0) {
            return false;
        }

        int currentRetry = taskLog.getRetryCount() != null ? taskLog.getRetryCount() : 0;
        if (currentRetry >= maxRetry) {
            log.warn("[重试管理] 任务重试次数已用尽: taskId={}, retryCount={}/{}",
                    task.getTaskId(), currentRetry, maxRetry);
            return false;
        }

        // 判断异常类型
        boolean isTimeout = taskLog.getStatus() != null && taskLog.getStatus() == LogStatusEnum.TIMEOUT.getCode();
        boolean isSystemError = isSystemException(exception);

        // 超时是否重试
        if (isTimeout) {
            boolean retryOnTimeout = task.getRetryOnTimeout() != null ? task.getRetryOnTimeout() : true;
            if (!retryOnTimeout) {
                log.info("[重试管理] 超时任务不重试: taskId={}", task.getTaskId());
                return false;
            }
        }

        // 是否仅系统异常重试
        boolean systemErrorOnly = task.getRetrySystemErrorOnly() != null ? task.getRetrySystemErrorOnly() : false;
        if (systemErrorOnly && !isSystemError && !isTimeout) {
            log.info("[重试管理] 业务异常不重试: taskId={}", task.getTaskId());
            return false;
        }

        return true;
    }

    /**
     * 计算下次重试的延迟时间（毫秒）
     *
     * @param task        任务配置
     * @param retryCount  当前重试次数
     * @return 延迟时间（毫秒）
     */
    public long calculateRetryDelayMs(SchedulerTask task, int retryCount) {
        int baseIntervalSec = task.getRetryInterval() != null ? task.getRetryInterval() : 10;
        long baseDelayMs = baseIntervalSec * 1000L;

        boolean exponentialBackoff = task.getRetryExponentialBackoff() != null 
                ? task.getRetryExponentialBackoff() : false;

        if (exponentialBackoff) {
            // 指数退避：baseDelay * 2^retryCount
            long delayMs = RetryStrategy.calculateNextDelayMs(retryCount, baseDelayMs);
            log.info("[重试管理] 指数退避计算: retryCount={}, baseDelay={}ms, nextDelay={}ms",
                    retryCount, baseDelayMs, delayMs);
            return delayMs;
        } else {
            // 固定间隔
            log.info("[重试管理] 固定间隔: retryCount={}, delay={}ms", retryCount, baseDelayMs);
            return baseDelayMs;
        }
    }

    /**
     * 创建重试日志
     *
     * @param originalLog 原始日志
     * @param task        任务配置
     * @param retryCount  重试次数
     * @return 重试日志ID
     */
    public Long createRetryLog(SchedulerTaskLog originalLog, SchedulerTask task, int retryCount) {
        SchedulerTaskLog retryLog = new SchedulerTaskLog();
        retryLog.setTaskId(task.getTaskId());
        retryLog.setTriggerTime(LocalDateTime.now());
        retryLog.setStatus(LogStatusEnum.RETRYING.getCode());
        retryLog.setShardIndex(originalLog.getShardIndex());
        retryLog.setShardTotal(originalLog.getShardTotal());
        retryLog.setRetryCount(retryCount);
        retryLog.setIsRetry(true);

        logMapper.insert(retryLog);

        log.info("[重试管理] 创建重试日志: originalLogId={}, retryLogId={}, taskId={}, retryCount={}",
                originalLog.getLogId(), retryLog.getLogId(), task.getTaskId(), retryCount);

        return retryLog.getLogId();
    }

    /**
     * 更新日志为重试耗尽
     */
    public void markMaxRetryFailed(Long logId, int retryCount, String lastErrorMsg) {
        SchedulerTaskLog updateLog = new SchedulerTaskLog();
        updateLog.setLogId(logId);
        LocalDateTime finishTime = LocalDateTime.now();
        updateLog.setFinishTime(finishTime);
        updateLog.setStatus(LogStatusEnum.MAX_RETRY_FAILED.getCode());
        updateLog.setRetryCount(retryCount);
        updateLog.setErrorMsg("重试次数已用尽: " + retryCount + "次。最后错误: " + lastErrorMsg);
        // 终态失败也写入耗时，避免日志耗时列为空
        updateLog.setCostMs(0L);
        try {
            SchedulerTaskLog origin = logMapper.selectById(logId);
            if (origin != null && origin.getTriggerTime() != null) {
                updateLog.setCostMs(Math.max(0L, Duration.between(origin.getTriggerTime(), finishTime).toMillis()));
            }
        } catch (Exception e) {
            log.warn("[重试管理] 回算执行耗时失败: logId={}", logId, e);
        }

        logMapper.updateById(updateLog);

        log.warn("[重试管理] 重试耗尽: logId={}, retryCount={}", logId, retryCount);
        MetricsManager.recordTaskTrigger("RETRY_EXHAUSTED", "max_retry_failed");
    }

    /**
     * 判断是否为系统异常
     * <p>
     * 系统异常包括：网络异常、连接异常、超时等基础设施问题。
     * 业务异常通常是业务逻辑返回的错误（如参数校验失败、业务规则不满足等）。
     */
    private boolean isSystemException(Throwable exception) {
        if (exception == null) {
            return false;
        }

        String exceptionName = exception.getClass().getName();

        // 系统异常判断
        return exceptionName.contains("TimeoutException")
                || exceptionName.contains("InterruptedException")
                || exceptionName.contains("ConnectException")
                || exceptionName.contains("SocketTimeoutException")
                || exceptionName.contains("RestClientException")
                || exceptionName.contains("ExecutorUnavailableException")
                || exceptionName.contains("RejectedExecutionException")
                || exception instanceof OutOfMemoryError
                || exception instanceof StackOverflowError;
    }

    /**
     * 解析异常类型描述
     */
    public String describeException(Throwable exception) {
        if (exception == null) {
            return "未知异常";
        }
        return exception.getClass().getSimpleName() + ": " + exception.getMessage();
    }
}
