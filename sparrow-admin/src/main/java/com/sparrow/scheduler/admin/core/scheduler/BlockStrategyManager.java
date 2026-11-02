package com.sparrow.scheduler.admin.core.scheduler;

import com.sparrow.scheduler.admin.entity.SchedulerTask;
import com.sparrow.scheduler.admin.enums.BlockStrategyEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 阻塞处理策略管理器
 * <p>
 * 当任务上次执行未完成，新的触发到来时，根据阻塞策略决定如何处理：
 * <ul>
 *   <li>SERIAL: 单机串行 - 上次未完成则本次跳过</li>
 *   <li>DISCARD: 丢弃后续 - 上次未完成则本次直接丢弃</li>
 *   <li>COVERAGE: 覆盖之前 - 中断上次执行，立即执行本次</li>
 *   <li>PARALLEL: 并行执行 - 上次未完成也执行本次</li>
 * </ul>
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Component
public class BlockStrategyManager {

    /**
     * 任务执行上下文：taskId -> ExecutionContext
     */
    private final Map<Long, ExecutionContext> executionContextMap = new ConcurrentHashMap<>();

    /**
     * 检查是否允许执行
     *
     * @param task 任务配置
     * @return 允许执行策略
     */
    public CheckResult checkBlock(SchedulerTask task) {
        Long taskId = task.getTaskId();
        BlockStrategyEnum strategy = BlockStrategyEnum.getByCode(task.getBlockStrategy());
        ExecutionContext context = executionContextMap.get(taskId);

        // 没有正在执行的上下文，允许执行
        if (context == null || !context.isRunning()) {
            return CheckResult.allow();
        }

        // 上次执行未完成，根据策略处理
        switch (strategy) {
            case SERIAL:
                // 单机串行：跳过本次
                log.info("[阻塞策略] 单机串行-跳过本次执行: taskId={}", taskId);
                return CheckResult.skip("上次执行未完成，本次跳过");

            case DISCARD:
                // 丢弃后续：丢弃本次
                log.info("[阻塞策略] 丢弃后续-丢弃本次执行: taskId={}", taskId);
                return CheckResult.discard("上次执行未完成，本次丢弃");

            case COVERAGE:
                // 覆盖之前：中断上次执行
                log.info("[阻塞策略] 覆盖之前-中断上次执行: taskId={}", taskId);
                interruptExecution(taskId, context);
                return CheckResult.allow();

            case PARALLEL:
                // 并行执行：允许执行
                log.info("[阻塞策略] 并行执行-允许本次执行: taskId={}", taskId);
                return CheckResult.allow();

            default:
                return CheckResult.allow();
        }
    }

    /**
     * 标记任务开始执行
     *
     * @param taskId 任务ID
     * @param future 执行Future
     */
    public void markRunning(Long taskId, Future<?> future) {
        ExecutionContext context = new ExecutionContext(future, Thread.currentThread());
        executionContextMap.put(taskId, context);
        log.debug("[阻塞策略] 标记执行中: taskId={}", taskId);
    }

    /**
     * 标记任务执行完成
     *
     * @param taskId 任务ID
     */
    public void markCompleted(Long taskId) {
        ExecutionContext context = executionContextMap.remove(taskId);
        if (context != null) {
            log.debug("[阻塞策略] 标记执行完成: taskId={}", taskId);
        }
    }

    /**
     * 检查任务是否正在执行
     *
     * @param taskId 任务ID
     * @return 是否正在执行
     */
    public boolean isRunning(Long taskId) {
        ExecutionContext context = executionContextMap.get(taskId);
        return context != null && context.isRunning();
    }

    /**
     * 中断执行
     */
    private void interruptExecution(Long taskId, ExecutionContext context) {
        try {
            // 取消Future
            if (context.getFuture() != null) {
                context.getFuture().cancel(true);
            }
            // 中断线程
            if (context.getThread() != null) {
                context.getThread().interrupt();
            }
            log.info("[阻塞策略] 已中断上次执行: taskId={}", taskId);
        } catch (Exception e) {
            log.warn("[阻塞策略] 中断执行异常: taskId={}", taskId, e);
        }
        executionContextMap.remove(taskId);
    }

    /**
     * 获取当前执行中的任务数
     */
    public int getRunningCount() {
        int count = 0;
        for (ExecutionContext context : executionContextMap.values()) {
            if (context.isRunning()) {
                count++;
            }
        }
        return count;
    }

    // ==================== 内部类 ====================

    /**
     * 执行上下文
     */
    private static class ExecutionContext {
        private final Future<?> future;
        private final Thread thread;
        private volatile boolean running;

        public ExecutionContext(Future<?> future, Thread thread) {
            this.future = future;
            this.thread = thread;
            this.running = true;
        }

        public boolean isRunning() {
            if (future != null && future.isDone()) {
                running = false;
            }
            return running;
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
    public static class CheckResult {
        private final boolean allowed;
        private final String reason;
        private final BlockAction action;

        private CheckResult(boolean allowed, String reason, BlockAction action) {
            this.allowed = allowed;
            this.reason = reason;
            this.action = action;
        }

        public static CheckResult allow() {
            return new CheckResult(true, null, BlockAction.EXECUTE);
        }

        public static CheckResult skip(String reason) {
            return new CheckResult(false, reason, BlockAction.SKIP);
        }

        public static CheckResult discard(String reason) {
            return new CheckResult(false, reason, BlockAction.DISCARD);
        }

        public boolean isAllowed() {
            return allowed;
        }

        public String getReason() {
            return reason;
        }

        public BlockAction getAction() {
            return action;
        }
    }

    /**
     * 阻塞动作
     */
    public enum BlockAction {
        EXECUTE("执行"),
        SKIP("跳过"),
        DISCARD("丢弃");

        private final String desc;

        BlockAction(String desc) {
            this.desc = desc;
        }

        public String getDesc() {
            return desc;
        }
    }
}
