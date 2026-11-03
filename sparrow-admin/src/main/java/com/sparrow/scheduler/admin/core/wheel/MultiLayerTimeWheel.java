package com.sparrow.scheduler.admin.core.wheel;

import com.sparrow.scheduler.common.monitor.MetricsManager;
import com.sparrow.scheduler.common.util.SnowflakeIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * 多层时间轮管理器
 * <p>
 * 实现三层时间轮结构，用于高效管理延时任务：
 * <ul>
 *   <li>秒轮：60个槽，每槽1秒，一圈60秒（处理0-60秒到期任务）</li>
 *   <li>分轮：60个槽，每槽60秒，一圈3600秒（处理60秒-1小时到期任务）</li>
 *   <li>时轮：24个槽，每槽3600秒，一圈24小时（处理1小时-24小时到期任务）</li>
 * </ul>
 * <p>
 * 降级逻辑：
 * <ul>
 *   <li>秒轮指针转满一圈 → 分轮前进一格 → 分轮当前槽任务降级到秒轮对应位置</li>
 *   <li>分轮指针转满一圈 → 时轮前进一格 → 时轮当前槽任务降级到分轮对应位置</li>
 * </ul>
 * <p>
 * 注意：当PersistentTimeWheel存在时，此类不会被创建（条件装配）
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Component
@ConditionalOnMissingBean(PersistentTimeWheel.class)
public class MultiLayerTimeWheel {

    /**
     * 秒轮：60个槽，每槽1秒
     */
    protected final TimeWheel secondWheel;

    /**
     * 分轮：60个槽，每槽60秒
     */
    protected final TimeWheel minuteWheel;

    /**
     * 时轮：24个槽，每槽3600秒
     */
    protected final TimeWheel hourWheel;

    /**
     * 任务注册表：taskId → TimerTask
     * 用于快速定位任务，支持O(1)取消
     */
    protected final Map<Long, TimerTask> taskRegistry = new ConcurrentHashMap<>();

    /**
     * 任务ID生成器
     */
    protected final SnowflakeIdGenerator idGenerator;

    /**
     * 推进线程池（单线程）
     */
    protected ScheduledExecutorService scheduler;

    /**
     * 推进任务Future
     */
    protected ScheduledFuture<?> advanceFuture;

    /**
     * 读写锁（保证并发安全）
     */
    protected final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    /**
     * 推进秒轮推进计数器（用于判断秒轮是否转满一圈）
     */
    protected long secondAdvanceCount = 0;

    /**
     * 分轮推进计数器（用于判断分轮是否转满一圈）
     */
    protected long minuteAdvanceCount = 0;

    /**
     * 运行状态
     */
    protected volatile boolean running = false;

    /**
     * 空闲降频推进配置
     * <p>
     * 优化点：当三层时间轮全部为空时，将推进频率从 1秒/次 降为 5秒/次，
     * 减少无任务时的 CPU 占用和锁竞争。一旦有新任务加入会立即恢复 1秒/次。
     */
    protected static final long IDLE_ADVANCE_INTERVAL_MS = 5_000L;

    /**
     * 正常推进间隔（毫秒）
     */
    protected static final long NORMAL_ADVANCE_INTERVAL_MS = 1_000L;

    /**
     * 当前推进间隔（动态调整）
     */
    protected volatile long currentAdvanceIntervalMs = NORMAL_ADVANCE_INTERVAL_MS;

    /**
     * 创建多层时间轮（使用默认配置）
     *
     * @param idGenerator ID生成器
     */
    public MultiLayerTimeWheel(SnowflakeIdGenerator idGenerator) {
        this.idGenerator = idGenerator;
        // 初始化三层时间轮
        // 秒轮：120槽 × 500ms = 60秒（tick=500ms，保证延时消息 P99 漂移 < 500ms）
        this.secondWheel = new TimeWheel(120, 500L);
        this.minuteWheel = new TimeWheel(60, 60_000L);     // 60槽，每槽60秒
        this.hourWheel = new TimeWheel(24, 3_600_000L);    // 24槽，每槽3600秒
    }

    /**
     * 启动时间轮推进
     * <p>
     * 始终以1秒固定频率推进。曾经有空闲降频优化（空轮时降为5秒），
     * 但降频恢复存在时序问题，导致新加入的短延时任务可能被延迟近一整圈（60秒）。
     */
    public synchronized void start() {
        if (running) {
            log.warn("TimeWheel is already running");
            return;
        }

        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "time-wheel-advancer");
            t.setDaemon(true);
            return t;
        });

        // 固定 500ms 频率推进（与秒轮 intervalMs 一致，保证漂移 < 500ms）
        advanceFuture = scheduler.scheduleAtFixedRate(
                this::advanceSecondWheel, 500, 500, TimeUnit.MILLISECONDS);

        // === 埋点7：定时更新待执行任务数 ===
        scheduler.scheduleAtFixedRate(() -> {
            try {
                MetricsManager.updateWheelPendingTasks(getTaskCount());
                MetricsManager.updatePendingMessages(getTaskCount());
            } catch (Exception e) {
                log.debug("Failed to update wheel pending tasks metrics", e);
            }
        }, 1, 1, TimeUnit.SECONDS);

        running = true;
        log.info("MultiLayerTimeWheel started");
    }

    /**
     * 检查并调整推进频率
     * <p>
     * 优化逻辑：
     * - 三层时间轮全空时，降到 5秒/次
     * - 有任务时，恢复 1秒/次
     */
    protected void adjustAdvanceInterval() {
        boolean allEmpty = secondWheel.isEmpty() && minuteWheel.isEmpty() && hourWheel.isEmpty();
        long targetInterval = allEmpty ? IDLE_ADVANCE_INTERVAL_MS : NORMAL_ADVANCE_INTERVAL_MS;

        if (targetInterval != currentAdvanceIntervalMs) {
            currentAdvanceIntervalMs = targetInterval;
            // 重新调度推进任务
            if (advanceFuture != null) {
                advanceFuture.cancel(false);
            }
            advanceFuture = scheduler.scheduleAtFixedRate(
                    this::advanceSecondWheel,
                    currentAdvanceIntervalMs,
                    currentAdvanceIntervalMs,
                    TimeUnit.MILLISECONDS);
            log.debug("Advance interval adjusted to {}ms (allEmpty={})",
                    currentAdvanceIntervalMs, allEmpty);
        }
    }

    /**
     * 停止时间轮推进
     */
    public synchronized void stop() {
        if (!running) {
            return;
        }

        if (advanceFuture != null) {
            advanceFuture.cancel(false);
        }
        if (scheduler != null) {
            scheduler.shutdown();
        }
        running = false;
        log.info("MultiLayerTimeWheel stopped");
    }

    /**
     * 添加延时任务
     *
     * @param delayMs 延时时间（毫秒）
     * @param callback 任务回调
     * @return 任务ID
     */
    public long addTask(long delayMs, Runnable callback) {
        return addTask(delayMs, callback, null);
    }

    /**
     * 添加延时任务（扩展方法，支持类型和业务参数）
     *
     * @param delayMs    延时时间（毫秒）
     * @param callback   任务回调
     * @param taskType   任务类型（用于持久化恢复）
     * @return 任务ID
     */
    public long addTask(long delayMs, Runnable callback, String taskType) {
        if (delayMs < 0) {
            delayMs = 0;
        }

        long taskId = idGenerator.nextId();
        long deadline = System.currentTimeMillis() + delayMs;
        TimerTask task = new TimerTask(taskId, deadline, callback);

        lock.writeLock().lock();
        try {
            addTaskToWheel(task, delayMs);
            taskRegistry.put(taskId, task);
            
            // === 埋点1：任务添加统计 ===
            MetricsManager.recordWheelTaskAdd("total");
            MetricsManager.incrementCounter(MetricsManager.DELAY_DELIVER_TOTAL, "topic", "timewheel");
            
            log.debug("Task added: taskId={}, delayMs={}", taskId, delayMs);
            return taskId;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * 取消任务
     *
     * @param taskId 任务ID
     * @return 是否成功取消
     */
    public boolean cancelTask(long taskId) {
        lock.writeLock().lock();
        try {
            TimerTask task = taskRegistry.get(taskId);
            if (task == null) {
                return false;
            }

            // 标记为取消
            task.cancel();

            // 从时间轮中移除（遍历三层查找并移除）
            boolean removed = removeTaskFromWheel(taskId);
            taskRegistry.remove(taskId);

            log.debug("Task cancelled: taskId={}, removed={}", taskId, removed);
            return true;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * 根据任务ID查找任务
     *
     * @param taskId 任务ID
     * @return 任务信息
     */
    public TimerTask getTask(long taskId) {
        return taskRegistry.get(taskId);
    }

    /**
     * 获取任务总数
     *
     * @return 任务数
     */
    public int getTaskCount() {
        return taskRegistry.size();
    }

    // ==================== 核心逻辑：任务添加 ====================

    /**
     * 将任务添加到合适的时间轮
     * 根据延时时间判断应该放入哪一层
     *
     * @param task    任务
     * @param delayMs 延时时间（毫秒）
     */
    protected void addTaskToWheel(TimerTask task, long delayMs) {
        if (delayMs <= 0) {
            // 立即执行的任务，直接放入秒轮当前槽
            secondWheel.addTask(task, 0);
        } else if (delayMs <= secondWheel.getTotalDurationMs()) {
            // 0-60秒：放入秒轮
            secondWheel.addTask(task, delayMs);
        } else if (delayMs <= minuteWheel.getTotalDurationMs()) {
            // 60秒-1小时：放入分轮
            minuteWheel.addTask(task, delayMs - secondWheel.getTotalDurationMs());
        } else if (delayMs <= hourWheel.getTotalDurationMs()) {
            // 1小时-24小时：放入时轮
            hourWheel.addTask(task, delayMs - minuteWheel.getTotalDurationMs());
        } else {
            // 超过24小时：放入时轮（理论上不支持，但做降级处理）
            log.warn("Task delay {}ms exceeds max supported duration, placing in hour wheel", delayMs);
            hourWheel.addTask(task, delayMs - minuteWheel.getTotalDurationMs());
        }
    }

    /**
     * 从时间轮中移除任务
     *
     * @param taskId 任务ID
     * @return 是否移除成功
     */
    protected boolean removeTaskFromWheel(long taskId) {
        // 依次从三层查找并移除
        if (secondWheel.removeTask(taskId)) return true;
        if (minuteWheel.removeTask(taskId)) return true;
        if (hourWheel.removeTask(taskId)) return true;
        return false;
    }

    // ==================== 核心逻辑：秒轮推进 ====================

    /**
     * 推进秒轮（每秒执行一次）
     * 1. 秒轮指针前进一步
     * 2. 取出当前槽的任务
     * 3. 处理到期任务
     * 4. 秒轮转满一圈时，推进分轮
     * <p>
     * 优化：推进后检查是否需要调整频率
     */
    protected void advanceSecondWheel() {
        lock.writeLock().lock();
        try {
            // === 埋点2：记录秒轮推进次数 ===
            MetricsManager.recordWheelAdvance("second");

            // 1. 推进秒轮指针
            secondAdvanceCount++;
            List<TimerTask> currentSlotTasks = secondWheel.advance();

            // === 埋点3：记录空推进 ===
            if (currentSlotTasks.isEmpty()) {
                MetricsManager.recordWheelEmptyAdvance("second");
            }

            // 2. 处理当前槽任务
            processSlotTasks(currentSlotTasks, secondWheel);

            // 3. 判断秒轮是否转满一圈（60次推进）
            if (secondAdvanceCount >= secondWheel.getSlotCount()) {
                secondAdvanceCount = 0;
                advanceMinuteWheel();
            }
        } catch (Exception e) {
            log.error("Error advancing second wheel", e);
        } finally {
            lock.writeLock().unlock();
        }
    }

    // ==================== 核心逻辑：分轮推进 ====================

    /**
     * 推进分轮（秒轮转满一圈时触发）
     * 1. 分轮指针前进一步
     * 2. 取出当前槽的任务
     * 3. 降级处理：将任务放入秒轮对应位置
     * 4. 分轮转满一圈时，推进时轮
     */
    protected void advanceMinuteWheel() {
        // === 埋点2：记录分轮推进次数 ===
        MetricsManager.recordWheelAdvance("minute");
        
        minuteAdvanceCount++;
        List<TimerTask> currentSlotTasks = minuteWheel.advance();

        // === 埋点3：记录空推进 ===
        if (currentSlotTasks.isEmpty()) {
            MetricsManager.recordWheelEmptyAdvance("minute");
        }

        // 降级处理：将分轮槽内的任务降级到秒轮
        for (TimerTask task : currentSlotTasks) {
            if (!task.isCancelled()) {
                long remainingMs = task.getDeadline() - System.currentTimeMillis();
                remainingMs = Math.max(0, remainingMs);
                secondWheel.addTask(task, remainingMs);
                // === 埋点4：记录任务降级次数（minute -> second）===
                MetricsManager.recordTaskDegrade("minute", "second");
            } else {
                taskRegistry.remove(task.getTaskId());
            }
        }

        // 判断分轮是否转满一圈（60次推进）
        if (minuteAdvanceCount >= minuteWheel.getSlotCount()) {
            minuteAdvanceCount = 0;
            advanceHourWheel();
        }
    }

    // ==================== 核心逻辑：时轮推进 ====================

    /**
     * 推进时轮（分轮转满一圈时触发）
     * 1. 时轮指针前进一步
     * 2. 取出当前槽的任务
     * 3. 降级处理：将任务放入分轮对应位置
     */
    protected void advanceHourWheel() {
        // === 埋点2：记录时轮推进次数 ===
        MetricsManager.recordWheelAdvance("hour");
        
        List<TimerTask> currentSlotTasks = hourWheel.advance();

        // === 埋点3：记录空推进 ===
        if (currentSlotTasks.isEmpty()) {
            MetricsManager.recordWheelEmptyAdvance("hour");
        }

        // 降级处理：将时轮槽内的任务降级到分轮
        for (TimerTask task : currentSlotTasks) {
            if (!task.isCancelled()) {
                long remainingMs = task.getDeadline() - System.currentTimeMillis();
                remainingMs = Math.max(0, remainingMs);
                minuteWheel.addTask(task, remainingMs);
                // === 埋点4：记录任务降级次数（hour -> minute）===
                MetricsManager.recordTaskDegrade("hour", "minute");
            } else {
                taskRegistry.remove(task.getTaskId());
            }
        }
    }

    /**
     * 槽内并行处理阈值：到期任务数超过该值时，按 taskId 分片交给 ForkJoinPool.commonPool() 并行执行回调。
     * <p>
     * 阈值设置为 1000，避免小批量场景创建/提交任务的 overhead 大于实际收益。
     */
    protected static final int PARALLEL_TRIGGER_THRESHOLD = 1_000;

    /**
     * 默认分片数（与机器 CPU 核数 * 2 挂钩，I/O 型回调较适用）
     */
    protected static final int PARALLEL_SHARD_COUNT = Math.max(4, Runtime.getRuntime().availableProcessors() * 2);

    // ==================== 核心逻辑：任务处理 ====================

    /**
     * 处理槽内的任务
     * 根据任务状态判断是执行、降级还是移除
     *
     * @param tasks  任务列表
     * @param wheel  所在的时间轮（用于判断是否需要降级）
     */
    protected void processSlotTasks(List<TimerTask> tasks, TimeWheel wheel) {
        if (tasks == null || tasks.isEmpty()) {
            return;
        }

        long currentTime = System.currentTimeMillis();

        // ---- Phase A: 分类（遍历一次，分成3组，减少分支判断影响） ----
        // cancelled：直接移除
        // expiredTasks：已到期（未取消），要触发回调
        // pendingReallocate：未到期（未取消），需要按 remainingMs 重新分配到下一层
        List<TimerTask> expiredTasks = new ArrayList<>(Math.min(tasks.size(), 2048));
        List<TimerTask> pendingReallocate = new ArrayList<>(Math.min(tasks.size() / 2, 1024));

        // 容差 = 秒轮 tick 间隔：取出的任务若距 deadline 不足一个 tick，直接触发，
        // 避免因严格 isExpired 判断导致消息被重新入队、多等一整圈。
        long expireToleranceMs = secondWheel.getIntervalMs();
        for (TimerTask task : tasks) {
            if (task.isCancelled()) {
                taskRegistry.remove(task.getTaskId());
                continue;
            }
            if (task.isExpired(currentTime, expireToleranceMs)) {
                expiredTasks.add(task);
            } else {
                pendingReallocate.add(task);
            }
        }

        // ---- Phase B: 触发到期任务（>1000 走并行分片，<=1000 保持原串行） ----
        if (!expiredTasks.isEmpty()) {
            if (expiredTasks.size() > PARALLEL_TRIGGER_THRESHOLD) {
                triggerExpiredInParallel(expiredTasks, currentTime);
            } else {
                triggerExpiredSerial(expiredTasks, currentTime);
            }
            // 无论串行/并行，都会在回调触发后从 taskRegistry 移除（并行内 remove，串行内也 remove）
        }

        // ---- Phase C: 未到期任务降级/重分配（始终串行，避免并发写 3 层时间轮结构） ----
        if (!pendingReallocate.isEmpty()) {
            for (TimerTask task : pendingReallocate) {
                long remainingMs = task.getDeadline() - currentTime;
                remainingMs = Math.max(0, remainingMs);

                if (wheel == minuteWheel || wheel == hourWheel) {
                    if (remainingMs <= secondWheel.getTotalDurationMs()) {
                        secondWheel.addTask(task, remainingMs);
                        MetricsManager.recordTaskDegrade(
                                wheel == minuteWheel ? "minute" : "hour", "second");
                    } else if (remainingMs <= minuteWheel.getTotalDurationMs()) {
                        minuteWheel.addTask(task, remainingMs);
                        if (wheel == hourWheel) {
                            MetricsManager.recordTaskDegrade("hour", "minute");
                        }
                    } else {
                        hourWheel.addTask(task, remainingMs);
                    }
                } else {
                    secondWheel.addTask(task, remainingMs);
                }
            }
        }
    }

    /**
     * 串行触发到期任务（<= 1000 条的小批量场景，减少线程池开销）
     */
    private void triggerExpiredSerial(List<TimerTask> expiredTasks, long currentTime) {
        for (TimerTask task : expiredTasks) {
            recordTriggerError(task, currentTime);
            executeTask(task);
            taskRegistry.remove(task.getTaskId());
        }
    }

    /**
     * 并行触发到期任务：
     * - 按 `taskId % PARALLEL_SHARD_COUNT` 分片
     * - 每片作为一个 Runnable 提交到 ForkJoinPool.commonPool()
     * - 主进程等待所有分片完成（CompletableFuture.allOf join）
     *   - 回调本身（executeTask 内）捕获异常 + Metrics 记录，不会让 shard 执行失败抛到主流程
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void triggerExpiredInParallel(List<TimerTask> expiredTasks, long currentTime) {
        final int shardCount = PARALLEL_SHARD_COUNT;
        final List<TimerTask>[] shards = (List<TimerTask>[]) new List[shardCount];
        for (int i = 0; i < shardCount; i++) shards[i] = new ArrayList<>(expiredTasks.size() / shardCount + 64);

        for (TimerTask task : expiredTasks) {
            // 注意：taskId 是 SnowflakeID（可能为负），用 & Long.MAX_VALUE 去掉符号位再取模，避免负模分到空 shard
            long absId = task.getTaskId() & Long.MAX_VALUE;
            int bucket = (int) (absId % shardCount);
            shards[bucket].add(task);
        }

        ForkJoinPool fjp = ForkJoinPool.commonPool();
        CompletableFuture<Void>[] futures = new CompletableFuture[shardCount];
        for (int i = 0; i < shardCount; i++) {
            final List<TimerTask> shard = shards[i];
            if (shard.isEmpty()) {
                futures[i] = CompletableFuture.completedFuture(null);
                continue;
            }
            final int shardIdx = i;
            futures[i] = CompletableFuture.runAsync(() -> {
                try {
                    for (TimerTask task : shard) {
                        try {
                            recordTriggerError(task, currentTime);
                            executeTask(task);
                        } finally {
                            taskRegistry.remove(task.getTaskId());
                        }
                    }
                } catch (Throwable th) {
                    log.warn("[时间轮并行] 分片{}执行异常(不影响其他分片): error={}", shardIdx, th.getMessage());
                }
            }, fjp);
        }

        try {
            CompletableFuture.allOf(futures).join();
        } catch (Throwable th) {
            // 分片内部已经吞异常，这里只是防 join 抛异常
            log.warn("[时间轮并行] 等待分片完成时异常: error={}", th.getMessage());
        }
        MetricsManager.incrementCounter("sparrow_wheel_parallel_trigger_batches",
                "wheel_size", String.valueOf(expiredTasks.size()),
                "shards", String.valueOf(shardCount));
    }

    /**
     * 埋点：记录触发误差
     */
    private void recordTriggerError(TimerTask task, long currentTime) {
        double triggerError = currentTime - task.getDeadline();
        MetricsManager.recordWheelTriggerError(Math.max(0, triggerError));
    }

    /**
     * 执行任务回调（捕获异常，隔离单个任务的失败）
     *
     * @param task 要执行的任务
     */
    protected void executeTask(TimerTask task) {
        try {
            log.debug("Executing task: taskId={}", task.getTaskId());
            task.getCallback().run();
            log.debug("Task executed successfully: taskId={}", task.getTaskId());
            // === 埋点6：记录任务触发成功 ===
            MetricsManager.recordWheelTaskTrigger("success");
        } catch (Exception e) {
            log.error("Task execution failed: taskId={}", task.getTaskId(), e);
            // === 埋点6：记录任务触发失败 ===
            MetricsManager.recordWheelTaskTrigger("fail");
        }
    }

    // ==================== 状态查询 ====================

    /**
     * 判断时间轮是否在运行
     *
     * @return 是否运行中
     */
    public boolean isRunning() {
        return running;
    }

    /**
     * 获取秒轮状态
     *
     * @return 秒轮信息
     */
    public String getSecondWheelStatus() {
        return secondWheel.toString();
    }

    /**
     * 获取分轮状态
     *
     * @return 分轮信息
     */
    public String getMinuteWheelStatus() {
        return minuteWheel.toString();
    }

    /**
     * 获取时轮状态
     *
     * @return 时轮信息
     */
    public String getHourWheelStatus() {
        return hourWheel.toString();
    }

    @Override
    public String toString() {
        return "MultiLayerTimeWheel{" +
                "running=" + running +
                ", tasks=" + taskRegistry.size() +
                ", second=" + secondWheel.getTotalTaskCount() +
                ", minute=" + minuteWheel.getTotalTaskCount() +
                ", hour=" + hourWheel.getTotalTaskCount() +
                '}';
    }
}
