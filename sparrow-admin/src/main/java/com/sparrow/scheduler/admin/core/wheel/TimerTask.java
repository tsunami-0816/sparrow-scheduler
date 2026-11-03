package com.sparrow.scheduler.admin.core.wheel;

import lombok.Getter;
import lombok.Setter;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 延时任务实体
 * <p>
 * 表示一个需要在未来某个时间点执行的任务，包含任务ID、到期时间、回调函数等信息。
 * 使用双向链表结构，便于在时间轮槽中进行O(1)的增删操作。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Getter
@Setter
public class TimerTask {

    /**
     * 任务ID（唯一标识）
     */
    private final long taskId;

    /**
     * 到期时间戳（毫秒）
     */
    private final long deadline;

    /**
     * 任务回调
     */
    private final Runnable callback;

    /**
     * 取消状态（原子操作，线程安全）
     */
    private final AtomicBoolean cancelled = new AtomicBoolean(false);

    /**
     * 剩余轮数（用于多层时间轮降级计算）
     * 当任务在当前层还有多少轮才能到期
     */
    private final AtomicInteger remainingRounds = new AtomicInteger(0);

    /**
     * 所属槽位的下一个任务指针（双向链表结构）
     */
    TimerTask next;

    /**
     * 所属槽位的上一个任务指针（双向链表结构）
     */
    TimerTask prev;

    /**
     * 任务在槽位中的索引位置（快速定位用）
     */
    private int slotIndex;

    /**
     * 创建任务
     *
     * @param taskId   任务ID
     * @param deadline 到期时间戳（毫秒）
     * @param callback 任务回调
     */
    public TimerTask(long taskId, long deadline, Runnable callback) {
        this.taskId = taskId;
        this.deadline = deadline;
        this.callback = callback;
    }

    /**
     * 创建任务（带初始剩余轮数）
     *
     * @param taskId           任务ID
     * @param deadline         到期时间戳（毫秒）
     * @param callback         任务回调
     * @param remainingRounds  初始剩余轮数
     */
    public TimerTask(long taskId, long deadline, Runnable callback, int remainingRounds) {
        this.taskId = taskId;
        this.deadline = deadline;
        this.callback = callback;
        this.remainingRounds.set(remainingRounds);
    }

    /**
     * 取消任务
     *
     * @return 是否成功取消
     */
    public boolean cancel() {
        return cancelled.compareAndSet(false, true);
    }

    /**
     * 判断任务是否已取消
     *
     * @return 是否已取消
     */
    public boolean isCancelled() {
        return cancelled.get();
    }

    /**
     * 判断任务是否到期
     *
     * @param currentTime 当前时间戳
     * @return 是否到期
     */
    public boolean isExpired(long currentTime) {
        return !cancelled.get() && currentTime >= deadline;
    }

    /**
     * 判断任务是否到期（带容差）
     * <p>
     * 当任务剩余时间小于等于容差时，视为到期。
     * 用于时间轮场景：任务从槽中取出时，若距 deadline 不足一个 tick 间隔，
     * 直接触发而非重新入队等待下一个 tick，避免额外一圈的延迟。
     *
     * @param currentTime  当前时间戳
     * @param toleranceMs  容差（毫秒），通常取时间轮 tick 间隔
     * @return 是否到期
     */
    public boolean isExpired(long currentTime, long toleranceMs) {
        return !cancelled.get() && (currentTime + toleranceMs) >= deadline;
    }

    /**
     * 获取剩余轮数
     *
     * @return 剩余轮数
     */
    public int getRemainingRounds() {
        return remainingRounds.get();
    }

    /**
     * 减少剩余轮数
     *
     * @param decrement 减少量
     * @return 减少后的剩余轮数
     */
    public int decrementRounds(int decrement) {
        return remainingRounds.updateAndGet(v -> Math.max(0, v - decrement));
    }

    /**
     * 设置剩余轮数
     *
     * @param rounds 轮数
     */
    public void setRemainingRounds(int rounds) {
        remainingRounds.set(rounds);
    }

    @Override
    public String toString() {
        return "TimerTask{" +
                "taskId=" + taskId +
                ", deadline=" + deadline +
                ", cancelled=" + cancelled.get() +
                ", remainingRounds=" + remainingRounds.get() +
                '}';
    }
}
