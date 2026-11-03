package com.sparrow.scheduler.admin.core.wheel;

import lombok.extern.slf4j.Slf4j;

import java.util.BitSet;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 单层时间轮
 * <p>
 * 时间轮的核心数据结构，由槽数组组成，通过指针在槽之间循环移动。
 * 每个槽代表一个时间刻度，当指针指向某槽时，该槽内的所有任务会被处理。
 * <p>
 * 时间轮参数示例（秒轮）：
 * - 槽数量：60
 * - 每槽间隔：1秒
 * - 一圈总时长：60秒
 * <p>
 * 优化点（v2.0）：
 * <ul>
 *   <li>使用 BitSet 记录非空槽位，O(1) 判断槽是否为空</li>
 *   <li>维护非空槽计数，O(1) 判断整个时间轮是否全空</li>
 *   <li>提供 nextNonEmptySlot 方法，支持跳跃式查找下一个有任务的槽</li>
 *   <li>空槽推进时跳过 drainAllTasks 调用，减少锁竞争</li>
 * </ul>
 *
 * @author Sparrow Scheduler Team
 * @version 2.0.0
 */
@Slf4j
public class TimeWheel {

    /**
     * 槽数组
     */
    private final TimeWheelSlot[] slots;

    /**
     * 当前指针位置（指向当前应该处理的槽）
     */
    private int currentPointer;

    /**
     * 每槽代表的时间间隔（毫秒）
     */
    private final long intervalMs;

    /**
     * 一圈总时长（毫秒）= slots.length * intervalMs
     */
    private final long totalDurationMs;

    /**
     * 锁（保证并发安全）
     */
    private final ReentrantLock lock = new ReentrantLock();

    /**
     * 非空槽位标记位图（bit=1 表示对应槽有任务）
     * 用于 O(1) 判断槽是否为空，支持快速跳跃查找
     */
    private final BitSet nonEmptySlots;

    /**
     * 非空槽计数（O(1) 判断时间轮是否全空）
     */
    private volatile int nonEmptyCount = 0;

    /**
     * 创建时间轮
     *
     * @param slotCount  槽数量
     * @param intervalMs 每槽间隔（毫秒）
     */
    public TimeWheel(int slotCount, long intervalMs) {
        if (slotCount <= 0) {
            throw new IllegalArgumentException("Slot count must be positive");
        }
        if (intervalMs <= 0) {
            throw new IllegalArgumentException("Interval must be positive");
        }
        this.slots = new TimeWheelSlot[slotCount];
        for (int i = 0; i < slotCount; i++) {
            this.slots[i] = new TimeWheelSlot(i);
        }
        this.currentPointer = 0;
        this.intervalMs = intervalMs;
        this.totalDurationMs = (long) slotCount * intervalMs;
        this.nonEmptySlots = new BitSet(slotCount);
        log.info("TimeWheel initialized: slots={}, interval={}ms, totalDuration={}ms",
                slotCount, intervalMs, totalDurationMs);
    }

    /**
     * 创建时间轮（默认槽数量60）
     *
     * @param intervalMs 每槽间隔（毫秒）
     */
    public TimeWheel(long intervalMs) {
        this(60, intervalMs);
    }

    /**
     * 添加任务到时间轮
     * 根据任务的剩余时间计算应该放入哪个槽位
     *
     * @param task          要添加的任务
     * @param remainingMs   任务剩余时间（毫秒）
     * @return 任务被放入的槽位索引
     */
    public int addTask(TimerTask task, long remainingMs) {
        if (task == null || remainingMs < 0) {
            return -1;
        }

        lock.lock();
        try {
            // 计算剩余轮数（任务需要经过几轮才能到期）
            int rounds = (int) (remainingMs / totalDurationMs);
            // 计算槽位索引（向上取整，避免 0<remainingMs<intervalMs 时被放回当前已处理槽导致延迟一整圈）
            int slotsToAdvance = (int) Math.ceil((double) remainingMs / intervalMs);
            int slotIndex = (currentPointer + slotsToAdvance) % slots.length;

            // 设置任务的剩余轮数
            task.setRemainingRounds(rounds);
            task.setSlotIndex(slotIndex);

            // 添加到对应槽位
            boolean wasEmpty = slots[slotIndex].isEmpty();
            slots[slotIndex].addTask(task);

            // 更新非空槽位标记
            if (wasEmpty) {
                nonEmptySlots.set(slotIndex);
                nonEmptyCount++;
            }

            log.debug("Task added to TimeWheel: taskId={}, slotIndex={}, rounds={}",
                    task.getTaskId(), slotIndex, rounds);
            return slotIndex;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 根据指定槽位索引添加任务
     *
     * @param task      要添加的任务
     * @param slotIndex 槽位索引
     */
    public void addTaskToSlot(TimerTask task, int slotIndex) {
        if (task == null || slotIndex < 0 || slotIndex >= slots.length) {
            return;
        }
        lock.lock();
        try {
            boolean wasEmpty = slots[slotIndex].isEmpty();
            slots[slotIndex].addTask(task);
            if (wasEmpty) {
                nonEmptySlots.set(slotIndex);
                nonEmptyCount++;
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 推进指针一格，并取出当前槽的任务
     * <p>
     * 优化：先检查目标槽是否为空，空槽直接返回空列表，跳过 drainAllTasks 调用
     *
     * @return 当前槽的所有任务
     */
    public List<TimerTask> advance() {
        lock.lock();
        try {
            // 推进指针
            currentPointer = (currentPointer + 1) % slots.length;

            // 优化：使用 BitSet 快速判断当前槽是否为空
            if (!nonEmptySlots.get(currentPointer)) {
                // 空槽，直接返回空列表，避免 drainAllTasks 的锁竞争
                return List.of();
            }

            // 获取当前槽的任务
            TimeWheelSlot slot = slots[currentPointer];
            List<TimerTask> tasks = slot.drainAllTasks();

            // 槽位已被清空，更新非空标记
            if (slot.isEmpty()) {
                nonEmptySlots.clear(currentPointer);
                nonEmptyCount--;
            }

            log.debug("TimeWheel advanced: pointer={}, tasks={}", currentPointer, tasks.size());
            return tasks;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 推进指针一格（不取出任务）
     *
     * @return 当前指针位置
     */
    public int advancePointer() {
        lock.lock();
        try {
            currentPointer = (currentPointer + 1) % slots.length;
            return currentPointer;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 查找从 fromIndex 开始（含）的下一个非空槽位索引
     * <p>
     * 用于空推进优化：当当前槽为空时，可快速定位下一个有任务的槽，
     * 配合上层判断是否可以降频推进。
     *
     * @param fromIndex 起始索引（含）
     * @return 下一个非空槽位索引，若没有返回 -1
     */
    public int nextNonEmptySlot(int fromIndex) {
        if (fromIndex < 0 || fromIndex >= slots.length) {
            return -1;
        }
        lock.lock();
        try {
            // BitSet 内部为 long 位运算，O(N/64) 复杂度
            int next = nonEmptySlots.nextSetBit(fromIndex);
            return next < 0 ? -1 : next;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 取出指定槽位的所有任务
     *
     * @param slotIndex 槽位索引
     * @return 任务列表
     */
    public List<TimerTask> drainSlotTasks(int slotIndex) {
        if (slotIndex < 0 || slotIndex >= slots.length) {
            return List.of();
        }
        lock.lock();
        try {
            if (!nonEmptySlots.get(slotIndex)) {
                return List.of();
            }
            List<TimerTask> tasks = slots[slotIndex].drainAllTasks();
            if (slots[slotIndex].isEmpty()) {
                nonEmptySlots.clear(slotIndex);
                nonEmptyCount--;
            }
            return tasks;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 减少当前槽所有任务的轮数（用于多层时间轮降级）
     * 当高层时间轮推进一格时，需要减少槽内任务的轮数
     *
     * @param slotIndex 槽位索引
     * @param decrement 减少量
     */
    public void decrementSlotRounds(int slotIndex, int decrement) {
        if (slotIndex < 0 || slotIndex >= slots.length) {
            return;
        }
        lock.lock();
        try {
            if (!nonEmptySlots.get(slotIndex)) {
                return;
            }
            TimeWheelSlot slot = slots[slotIndex];
            List<TimerTask> tasks = slot.getAllTasks();
            for (TimerTask task : tasks) {
                task.decrementRounds(decrement);
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * 获取指定槽位
     *
     * @param slotIndex 槽位索引
     * @return 槽位对象
     */
    public TimeWheelSlot getSlot(int slotIndex) {
        if (slotIndex < 0 || slotIndex >= slots.length) {
            return null;
        }
        return slots[slotIndex];
    }

    /**
     * 根据任务ID移除任务
     *
     * @param taskId 任务ID
     * @return 是否成功移除
     */
    public boolean removeTask(long taskId) {
        lock.lock();
        try {
            for (int i = 0; i < slots.length; i++) {
                if (!nonEmptySlots.get(i)) {
                    continue; // 跳过空槽，优化遍历
                }
                TimerTask task = slots[i].findTask(taskId);
                if (task != null) {
                    boolean removed = slots[i].removeTask(task);
                    if (removed && slots[i].isEmpty()) {
                        nonEmptySlots.clear(i);
                        nonEmptyCount--;
                    }
                    return removed;
                }
            }
            return false;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 根据任务ID查找任务
     *
     * @param taskId 任务ID
     * @return 任务（如果找到）
     */
    public TimerTask findTask(long taskId) {
        lock.lock();
        try {
            for (int i = 0; i < slots.length; i++) {
                if (!nonEmptySlots.get(i)) {
                    continue;
                }
                TimerTask task = slots[i].findTask(taskId);
                if (task != null) {
                    return task;
                }
            }
            return null;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 获取当前指针位置
     *
     * @return 指针位置
     */
    public int getCurrentPointer() {
        return currentPointer;
    }

    /**
     * 获取指定索引的槽
     *
     * @param index 索引
     * @return 槽对象
     */
    public TimeWheelSlot getSlotAt(int index) {
        return slots[index];
    }

    /**
     * 获取槽数量
     *
     * @return 槽数量
     */
    public int getSlotCount() {
        return slots.length;
    }

    /**
     * 获取每槽间隔（毫秒）
     *
     * @return 间隔
     */
    public long getIntervalMs() {
        return intervalMs;
    }

    /**
     * 获取一圈总时长（毫秒）
     *
     * @return 总时长
     */
    public long getTotalDurationMs() {
        return totalDurationMs;
    }

    /**
     * 判断时间轮是否为空（所有槽都为空）
     * <p>
     * 优化：O(1) 复杂度，直接读取计数器
     *
     * @return 是否为空
     */
    public boolean isEmpty() {
        return nonEmptyCount == 0;
    }

    /**
     * 获取所有任务总数
     *
     * @return 任务数
     */
    public int getTotalTaskCount() {
        int total = 0;
        for (TimeWheelSlot slot : slots) {
            total += slot.size();
        }
        return total;
    }

    /**
     * 获取非空槽数量
     *
     * @return 非空槽数
     */
    public int getNonEmptyCount() {
        return nonEmptyCount;
    }

    @Override
    public String toString() {
        return "TimeWheel{" +
                "slots=" + slots.length +
                ", currentPointer=" + currentPointer +
                ", intervalMs=" + intervalMs +
                ", totalDurationMs=" + totalDurationMs +
                ", totalTasks=" + getTotalTaskCount() +
                ", nonEmptySlots=" + nonEmptyCount +
                '}';
    }
}
