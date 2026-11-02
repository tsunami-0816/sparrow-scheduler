package com.sparrow.scheduler.admin.core.wheel;

import com.sparrow.scheduler.common.monitor.MetricsManager;
import com.sparrow.scheduler.common.util.SnowflakeIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 持久化时间轮
 * <p>
 * 继承MultiLayerTimeWheel，增加Redis持久化与集群重启恢复能力。
 * <p>
 * 核心功能：
 * <ul>
 *   <li>任务添加时异步写入Redis ZSet（score=到期时间戳，value=JSON序列化数据）</li>
 *   <li>项目启动时从Redis加载未到期任务，重新放入本地时间轮</li>
 *   <li>任务到期执行、取消时同步从Redis删除</li>
 *   <li>定期巡检校正：每分钟对比本地与Redis数据，修复不一致</li>
 *   <li>Redis不可用时降级为纯内存模式</li>
 * </ul>
 * <p>
 * 优化点（v2.0）：
 * <ul>
 *   <li>引入 Redis Hash 索引（taskId -> member），删除任务从 O(N) 降为 O(1)</li>
 *   <li>巡检使用 Pipeline 批量执行 Redis 命令，减少网络往返</li>
 *   <li>启动加载使用游标分页，避免大 ZSet 一次性加载</li>
 * </ul>
 *
 * @author Sparrow Scheduler Team
 * @version 2.0.0
 */
@Slf4j
@Primary
@Component
@SuppressWarnings("deprecation")
public class PersistentTimeWheel extends MultiLayerTimeWheel {

    /**
     * Redis ZSet Key（存储任务 member，score=到期时间戳）
     */
    public static final String REDIS_KEY = "sparrow:timewheel:tasks";

    /**
     * Redis Hash Key（taskId -> member 索引，用于 O(1) 删除）
     * <p>
     * 优化点：避免删除任务时全量扫描 ZSet
     */
    public static final String REDIS_INDEX_KEY = "sparrow:timewheel:tasks:index";

    /**
     * Redis操作超时时间（秒）
     */
    private static final int REDIS_TIMEOUT_SECONDS = 3;

    /**
     * 巡检间隔（分钟）
     */
    private static final int INSPECT_INTERVAL_MINUTES = 1;

    /**
     * 启动加载分页大小（避免一次性加载大 ZSet）
     */
    private static final long LOAD_PAGE_SIZE = 1000L;

    /**
     * 异步写入线程池
     */
    private final ScheduledExecutorService asyncWriter;

    /**
     * 巡检线程池
     */
    private ScheduledExecutorService inspectScheduler;

    /**
     * 巡检任务Future
     */
    private ScheduledFuture<?> inspectFuture;

    /**
     * Redis模板
     */
    private StringRedisTemplate redisTemplate;

    /**
     * Redis可用状态
     */
    private final AtomicBoolean redisAvailable = new AtomicBoolean(false);

    /**
     * 启动加载幂等标记
     */
    private final AtomicBoolean loadedFromRedis = new AtomicBoolean(false);

    /**
     * 创建持久化时间轮
     *
     * @param idGenerator      ID生成器
     * @param redisTemplate    Redis模板
     */
    public PersistentTimeWheel(SnowflakeIdGenerator idGenerator, StringRedisTemplate redisTemplate) {
        super(idGenerator);
        this.redisTemplate = redisTemplate;
        this.asyncWriter = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "time-wheel-async-writer");
            t.setDaemon(true);
            return t;
        });
        checkRedisConnection();
        log.info("PersistentTimeWheel initialized, Redis available: {}", redisAvailable.get());
    }

    /**
     * 启动时从Redis加载任务
     */
    @PostConstruct
    public void init() {
        loadTasksFromRedis();
        startInspection();
        log.info("PersistentTimeWheel initialized");
    }

    /**
     * 销毁时停止巡检
     */
    @PreDestroy
    public void cleanup() {
        stopInspection();
        asyncWriter.shutdown();
        log.info("PersistentTimeWheel cleanup");
    }

    // ==================== Redis连接检测 ====================

    /**
     * 检测Redis连接状态
     * <p>
     * 使用 {@code redisTemplate.execute(RedisCallback)} 检测 ping，
     * 避免已过时的 {@code RedisConnectionFactory.getConnection()}
     */
    private void checkRedisConnection() {
        try {
            String pong = redisTemplate.execute(
                    (org.springframework.data.redis.core.RedisCallback<String>) connection -> connection.ping());
            redisAvailable.set("PONG".equals(pong));
            log.info("Redis connection check: {}", redisAvailable.get() ? "OK" : "FAILED");
        } catch (Exception e) {
            redisAvailable.set(false);
            log.warn("Redis connection failed, will use memory-only mode: {}", e.getMessage());
        }
    }

    /**
     * 检查Redis是否可用（内部使用，含自动重连）
     *
     * @return 是否可用
     */
    private boolean checkRedisAvailable() {
        if (!redisAvailable.get()) {
            try {
                checkRedisConnection();
            } catch (Exception ignored) {
            }
        }
        return redisAvailable.get();
    }

    // ==================== 任务添加 ====================

    /**
     * 添加延时任务（持久化版本）
     *
     * @param delayMs  延时时间（毫秒）
     * @param callback 任务回调
     * @return 任务ID
     */
    @Override
    public long addTask(long delayMs, Runnable callback) {
        long taskId = super.addTask(delayMs, callback);

        // 异步写入Redis
        if (checkRedisAvailable()) {
            asyncWriteToRedis(taskId, delayMs, null);
        } else {
            log.debug("Redis unavailable, task only stored in memory: taskId={}", taskId);
        }

        return taskId;
    }

    /**
     * 添加延时任务（持久化版本，带类型和参数）
     *
     * @param delayMs   延时时间（毫秒）
     * @param callback  任务回调
     * @param taskType  任务类型
     * @param bizParam  业务参数
     * @return 任务ID
     */
    public long addTask(long delayMs, Runnable callback, String taskType, String bizParam) {
        long taskId = super.addTask(delayMs, callback, taskType);

        // 异步写入Redis
        if (checkRedisAvailable()) {
            asyncWriteToRedis(taskId, delayMs, taskType, bizParam);
        } else {
            log.debug("Redis unavailable, task only stored in memory: taskId={}", taskId);
        }

        return taskId;
    }

    // ==================== 任务取消 ====================

    /**
     * 取消任务（持久化版本）
     *
     * @param taskId 任务ID
     * @return 是否成功取消
     */
    @Override
    public boolean cancelTask(long taskId) {
        boolean result = super.cancelTask(taskId);

        // 同步从Redis删除
        if (result && checkRedisAvailable()) {
            removeFromRedis(taskId);
        }

        return result;
    }

    // ==================== Redis持久化操作（优化版） ====================

    /**
     * 异步写入任务到Redis
     *
     * @param taskId  任务ID
     * @param delayMs 延时时间
     * @param taskType 任务类型
     */
    private void asyncWriteToRedis(long taskId, long delayMs, String taskType) {
        asyncWriter.submit(() -> {
            try {
                long deadline = System.currentTimeMillis() + delayMs;
                PersistentTaskDTO dto = PersistentTaskDTO.of(taskId, taskType, deadline);
                writeToRedis(dto);
            } catch (Exception e) {
                log.error("Failed to async write task to Redis: taskId={}", taskId, e);
            }
        });
    }

    /**
     * 异步写入任务到Redis（带业务参数）
     *
     * @param taskId   任务ID
     * @param delayMs  延时时间
     * @param taskType 任务类型
     * @param bizParam 业务参数
     */
    private void asyncWriteToRedis(long taskId, long delayMs, String taskType, String bizParam) {
        asyncWriter.submit(() -> {
            try {
                long deadline = System.currentTimeMillis() + delayMs;
                PersistentTaskDTO dto = PersistentTaskDTO.builder()
                        .taskId(taskId)
                        .taskType(taskType)
                        .deadline(deadline)
                        .bizParam(bizParam)
                        .createTime(System.currentTimeMillis())
                        .version(1)
                        .build();
                writeToRedis(dto);
            } catch (Exception e) {
                log.error("Failed to async write task to Redis: taskId={}", taskId, e);
            }
        });
    }

    /**
     * 同步写入任务到Redis
     * <p>
     * 优化点：同时写入 ZSet 和 Hash 索引，保证删除时 O(1) 查找
     *
     * @param dto 任务DTO
     */
    private void writeToRedis(PersistentTaskDTO dto) {
        if (!checkRedisAvailable()) {
            return;
        }
        try {
            String member = dto.toJson();
            double score = dto.getDeadline();
            String taskIdStr = String.valueOf(dto.getTaskId());

            // 优化：使用 Pipeline 一次性写入 ZSet + Hash 索引，减少网络往返
            redisTemplate.executePipelined((org.springframework.data.redis.core.RedisCallback<Object>) connection -> {
                // 1. 写入 ZSet（score=到期时间戳）
                connection.zAdd(REDIS_KEY.getBytes(), score, member.getBytes());
                // 2. 写入 Hash 索引（taskId -> member），用于 O(1) 删除
                connection.hSet(REDIS_INDEX_KEY.getBytes(), taskIdStr.getBytes(), member.getBytes());
                return null;
            });
            log.debug("Task written to Redis: taskId={}, deadline={}", dto.getTaskId(), dto.getDeadline());
        } catch (Exception e) {
            redisAvailable.set(false);
            log.error("Failed to write task to Redis: taskId={}", dto.getTaskId(), e);
        }
    }

    /**
     * 从Redis删除任务
     * <p>
     * 优化点：通过 Hash 索引 O(1) 获取 member，避免全量扫描 ZSet
     *
     * @param taskId 任务ID
     */
    private void removeFromRedis(long taskId) {
        if (!checkRedisAvailable()) {
            return;
        }
        try {
            String taskIdStr = String.valueOf(taskId);

            // 优化：先从 Hash 索引 O(1) 获取 member
            String member = (String) redisTemplate.opsForHash().get(REDIS_INDEX_KEY, taskIdStr);

            if (member != null) {
                // 优化：使用 Pipeline 一次性删除 ZSet + Hash 索引
                redisTemplate.executePipelined((org.springframework.data.redis.core.RedisCallback<Object>) connection -> {
                    byte[] keyBytes = REDIS_KEY.getBytes();
                    byte[] indexKeyBytes = REDIS_INDEX_KEY.getBytes();
                    byte[] taskIdBytes = taskIdStr.getBytes();
                    byte[] memberBytes = member.getBytes();
                    connection.zRem(keyBytes, memberBytes);
                    connection.hDel(indexKeyBytes, taskIdBytes);
                    return null;
                });
                log.debug("Task removed from Redis: taskId={}", taskId);
            } else {
                // 索引未命中，降级为旧逻辑（兼容历史数据）
                log.debug("Task index miss, fallback to scan: taskId={}", taskId);
                removeFromRedisByScan(taskId);
            }
        } catch (Exception e) {
            redisAvailable.set(false);
            log.error("Failed to remove task from Redis: taskId={}", taskId, e);
        }
    }

    /**
     * 降级删除：通过扫描 ZSet 查找并删除任务（兼容历史无索引数据）
     *
     * @param taskId 任务ID
     */
    private void removeFromRedisByScan(long taskId) {
        try {
            Set<String> members = redisTemplate.opsForZSet().rangeByScore(
                    REDIS_KEY, 0, Double.MAX_VALUE);
            if (members != null) {
                for (String member : members) {
                    PersistentTaskDTO dto = PersistentTaskDTO.fromJson(member);
                    if (dto != null && taskId == dto.getTaskId()) {
                        redisTemplate.opsForZSet().remove(REDIS_KEY, member);
                        redisTemplate.opsForHash().delete(REDIS_INDEX_KEY, String.valueOf(taskId));
                        log.debug("Task removed from Redis (scan fallback): taskId={}", taskId);
                        break;
                    }
                }
            }
        } catch (Exception e) {
            log.error("Failed to remove task by scan: taskId={}", taskId, e);
        }
    }

    /**
     * 从Redis删除指定的member
     *
     * @param member member字符串
     */
    private void removeMemberFromRedis(String member) {
        if (!checkRedisAvailable()) {
            return;
        }
        try {
            redisTemplate.opsForZSet().remove(REDIS_KEY, member);
            // 同时清理 Hash 索引（如果存在）
            PersistentTaskDTO dto = PersistentTaskDTO.fromJson(member);
            if (dto != null) {
                redisTemplate.opsForHash().delete(REDIS_INDEX_KEY, String.valueOf(dto.getTaskId()));
            }
        } catch (Exception e) {
            redisAvailable.set(false);
            log.error("Failed to remove member from Redis", e);
        }
    }

    // ==================== 启动加载（分页优化） ====================

    /**
     * 从Redis加载所有未到期的任务
     * <p>
     * 优化点：使用 ZSet 游标分页加载，避免一次性加载大 ZSet 导致内存峰值
     */
    private void loadTasksFromRedis() {
        if (loadedFromRedis.get()) {
            log.debug("Tasks already loaded from Redis, skipping");
            return;
        }

        if (!checkRedisAvailable()) {
            log.warn("Redis unavailable, skip loading tasks");
            loadedFromRedis.set(true);
            return;
        }

        try {
            long currentTime = System.currentTimeMillis();
            int totalLoaded = 0;
            int totalExpired = 0;
            int totalPages = 0;

            // 优化：分页加载，每页 LOAD_PAGE_SIZE 条
            long offset = 0;
            while (true) {
                // 使用 ZRANGEBYSCORE 分页：从 currentTime 到 +inf，按 score 升序
                Set<String> members = redisTemplate.opsForZSet()
                        .rangeByScore(REDIS_KEY, currentTime, Double.MAX_VALUE, offset, LOAD_PAGE_SIZE);

                if (members == null || members.isEmpty()) {
                    break;
                }

                totalPages++;
                int pageLoaded = 0;
                int pageExpired = 0;

                for (String member : members) {
                    try {
                        PersistentTaskDTO dto = PersistentTaskDTO.fromJson(member);
                        if (dto == null) {
                            removeMemberFromRedis(member);
                            continue;
                        }

                        if (dto.isExpired()) {
                            pageExpired++;
                            handleExpiredTask(dto, member);
                        } else {
                            loadTaskToWheel(dto);
                            pageLoaded++;
                        }
                    } catch (Exception e) {
                        log.error("Failed to load task from Redis", e);
                    }
                }

                totalLoaded += pageLoaded;
                totalExpired += pageExpired;
                offset += members.size();

                // 不足一页，说明已加载完毕
                if (members.size() < LOAD_PAGE_SIZE) {
                    break;
                }
            }

            log.info("Tasks loaded: active={}, expired={}, totalPages={}", totalLoaded, totalExpired, totalPages);
        } catch (Exception e) {
            redisAvailable.set(false);
            log.error("Failed to load tasks from Redis", e);
        } finally {
            loadedFromRedis.set(true);
        }
    }

    /**
     * 将任务加载到时间轮
     *
     * @param dto 任务DTO
     */
    private void loadTaskToWheel(PersistentTaskDTO dto) {
        long remainingMs = dto.getRemainingMs();
        long taskId = dto.getTaskId();

        // 创建一个占位的回调（实际业务需要注册回调处理器）
        Runnable callback = () -> {
            log.info("Persistent task executed: taskId={}, taskType={}, bizParam={}",
                    taskId, dto.getTaskType(), dto.getBizParam());
            // 任务执行后从Redis删除
            removeFromRedis(taskId);
        };

        // 创建TimerTask并添加到时间轮
        TimerTask task = new TimerTask(taskId, dto.getDeadline(), callback);
        lock.writeLock().lock();
        try {
            addTaskToWheel(task, remainingMs);
            taskRegistry.put(taskId, task);
            log.debug("Task loaded to wheel: taskId={}, remainingMs={}", taskId, remainingMs);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * 处理已过期的任务
     *
     * @param dto    任务DTO
     * @param member Redis中的member
     */
    private void handleExpiredTask(PersistentTaskDTO dto, String member) {
        log.warn("Found expired task in Redis: taskId={}, deadline={}",
                dto.getTaskId(), dto.getDeadline());

        // 从Redis删除过期任务
        removeMemberFromRedis(member);

        // 如果任务在有效期内（比如刚刚过期），立即执行
        long now = System.currentTimeMillis();
        long expiredMs = now - dto.getDeadline();
        if (expiredMs <= 60000) { // 过期不超过1分钟
            log.info("Executing expired task immediately: taskId={}, expiredMs={}",
                    dto.getTaskId(), expiredMs);
            try {
                // 执行任务回调
                Runnable callback = () -> log.info("Expired task executed: taskId={}", dto.getTaskId());
                callback.run();
            } catch (Exception e) {
                log.error("Failed to execute expired task: taskId={}", dto.getTaskId(), e);
            }
        } else {
            log.info("Discarding expired task (too old): taskId={}, expiredMs={}",
                    dto.getTaskId(), expiredMs);
        }
    }

    // ==================== 定期巡检（Pipeline 优化） ====================

    /**
     * 启动定期巡检
     */
    private void startInspection() {
        inspectScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "time-wheel-inspector");
            t.setDaemon(true);
            return t;
        });

        inspectFuture = inspectScheduler.scheduleAtFixedRate(
                this::inspectAndCorrect,
                INSPECT_INTERVAL_MINUTES,
                INSPECT_INTERVAL_MINUTES,
                TimeUnit.MINUTES);

        log.info("Inspection started, interval: {} minutes", INSPECT_INTERVAL_MINUTES);
    }

    /**
     * 停止定期巡检
     */
    private void stopInspection() {
        if (inspectFuture != null) {
            inspectFuture.cancel(false);
        }
        if (inspectScheduler != null) {
            inspectScheduler.shutdown();
        }
        log.info("Inspection stopped");
    }

    /**
     * 巡检并校正任务数据
     * <p>
     * 优化点：
     * 1. 使用 Hash 索引 O(1) 判断任务是否在 Redis 中（替代全量扫描）
     * 2. 本地缺失任务批量同步到 Redis 时使用 Pipeline
     */
    private void inspectAndCorrect() {
        if (!checkRedisAvailable()) {
            log.debug("Redis unavailable, skip inspection");
            return;
        }

        try {
            log.debug("Starting inspection...");

            // 1. 获取Redis中的所有任务
            Set<String> redisMembers = redisTemplate.opsForZSet()
                    .rangeByScore(REDIS_KEY, 0, Double.MAX_VALUE);

            if (redisMembers == null || redisMembers.isEmpty()) {
                // Redis为空，本地仍有任务，可能需要同步到Redis
                int localCount = getTaskCount();
                if (localCount > 0) {
                    log.warn("Redis is empty but local has {} tasks, syncing to Redis", localCount);
                    syncLocalTasksToRedis();
                }
                return;
            }

            // 2. 获取本地时间轮中的任务ID集合
            Set<Long> localTaskIds = taskRegistry.keySet();

            // 3. 对比差异（Redis -> 本地）
            int onlyInRedis = 0;
            int onlyInLocal = 0;
            int expiredInRedis = 0;
            List<String> expiredMembers = new ArrayList<>();

            for (String member : redisMembers) {
                try {
                    PersistentTaskDTO dto = PersistentTaskDTO.fromJson(member);
                    if (dto == null) {
                        expiredMembers.add(member);
                        continue;
                    }

                    long taskId = dto.getTaskId();

                    if (dto.isExpired()) {
                        // Redis中有过期任务，清理
                        expiredInRedis++;
                        expiredMembers.add(member);
                    } else if (!localTaskIds.contains(taskId)) {
                        // Redis中有但本地没有，重新加载
                        onlyInRedis++;
                        log.warn("Task only exists in Redis, reloading: taskId={}", taskId);
                        loadTaskToWheel(dto);
                    }
                } catch (Exception e) {
                    log.error("Failed to inspect task", e);
                }
            }

            // 优化：使用 Pipeline 批量清理过期 member
            if (!expiredMembers.isEmpty()) {
                batchRemoveMembers(expiredMembers);
            }

            // 4. 检查本地任务是否都在Redis中（优化：通过 Hash 索引 O(1) 判断）
            List<TimerTask> tasksToSync = new ArrayList<>();
            for (Long taskId : localTaskIds) {
                TimerTask task = taskRegistry.get(taskId);
                if (task != null && !task.isCancelled()) {
                    if (!isTaskInRedis(taskId)) {
                        onlyInLocal++;
                        tasksToSync.add(task);
                    }
                }
            }

            // 优化：使用 Pipeline 批量同步本地缺失任务到 Redis
            if (!tasksToSync.isEmpty()) {
                batchSyncTasksToRedis(tasksToSync);
            }

            if (onlyInRedis > 0 || onlyInLocal > 0 || expiredInRedis > 0) {
                log.info("Inspection result: onlyInRedis={}, onlyInLocal={}, expiredInRedis={}",
                        onlyInRedis, onlyInLocal, expiredInRedis);
            }

        } catch (Exception e) {
            redisAvailable.set(false);
            log.error("Inspection failed", e);
        }
    }

    /**
     * 优化：使用 Pipeline 批量删除多个 member
     */
    private void batchRemoveMembers(List<String> members) {
        try {
            redisTemplate.executePipelined((org.springframework.data.redis.core.RedisCallback<Object>) connection -> {
                byte[] keyBytes = REDIS_KEY.getBytes();
                byte[] indexKeyBytes = REDIS_INDEX_KEY.getBytes();
                for (String member : members) {
                    byte[] memberBytes = member.getBytes();
                    connection.zRem(keyBytes, memberBytes);
                    // 同时清理 Hash 索引
                    PersistentTaskDTO dto = PersistentTaskDTO.fromJson(member);
                    if (dto != null) {
                        connection.hDel(indexKeyBytes, String.valueOf(dto.getTaskId()).getBytes());
                    }
                }
                return null;
            });
            log.debug("Batch removed {} expired members via pipeline", members.size());
        } catch (Exception e) {
            log.error("Batch remove members failed", e);
        }
    }

    /**
     * 优化：使用 Pipeline 批量同步任务到 Redis
     */
    private void batchSyncTasksToRedis(List<TimerTask> tasks) {
        try {
            redisTemplate.executePipelined((org.springframework.data.redis.core.RedisCallback<Object>) connection -> {
                byte[] keyBytes = REDIS_KEY.getBytes();
                byte[] indexKeyBytes = REDIS_INDEX_KEY.getBytes();
                for (TimerTask task : tasks) {
                    PersistentTaskDTO dto = PersistentTaskDTO.of(task.getTaskId(), task.getDeadline());
                    String member = dto.toJson();
                    connection.zAdd(keyBytes, dto.getDeadline(), member.getBytes());
                    connection.hSet(indexKeyBytes,
                            String.valueOf(task.getTaskId()).getBytes(),
                            member.getBytes());
                }
                return null;
            });
            log.info("Batch synced {} local tasks to Redis via pipeline", tasks.size());
        } catch (Exception e) {
            log.error("Batch sync tasks to Redis failed", e);
        }
    }

    /**
     * 检查任务是否在Redis中
     * <p>
     * 优化：通过 Hash 索引 O(1) 判断，替代全量扫描
     *
     * @param taskId 任务ID
     * @return 是否存在
     */
    private boolean isTaskInRedis(long taskId) {
        try {
            // 优化：O(1) 查询 Hash 索引
            Object member = redisTemplate.opsForHash().get(REDIS_INDEX_KEY, String.valueOf(taskId));
            return member != null;
        } catch (Exception e) {
            log.debug("Failed to check task in Redis", e);
            return false;
        }
    }

    /**
     * 同步单个任务到Redis
     *
     * @param task 任务
     */
    private void syncTaskToRedis(TimerTask task) {
        try {
            PersistentTaskDTO dto = PersistentTaskDTO.of(task.getTaskId(), task.getDeadline());
            writeToRedis(dto);
        } catch (Exception e) {
            log.error("Failed to sync task to Redis: taskId={}", task.getTaskId(), e);
        }
    }

    /**
     * 同步所有本地任务到Redis
     */
    private void syncLocalTasksToRedis() {
        List<TimerTask> tasks = new ArrayList<>();
        for (TimerTask task : taskRegistry.values()) {
            if (!task.isCancelled()) {
                tasks.add(task);
            }
        }
        if (!tasks.isEmpty()) {
            batchSyncTasksToRedis(tasks);
        }
        log.info("Synced {} local tasks to Redis", tasks.size());
    }

    // ==================== 覆盖任务执行逻辑 ====================

    /**
     * 执行任务（覆盖父类方法，增加Redis删除逻辑和埋点）
     *
     * @param task 要执行的任务
     */
    @Override
    protected void executeTask(TimerTask task) {
        long currentTime = System.currentTimeMillis();
        // === 埋点：计算触发误差 ===
        double triggerError = currentTime - task.getDeadline();
        MetricsManager.recordWheelTriggerError(Math.max(0, triggerError));

        try {
            log.debug("Executing persistent task: taskId={}", task.getTaskId());
            task.getCallback().run();
            log.debug("Persistent task executed successfully: taskId={}", task.getTaskId());
            // === 埋点：记录任务触发成功 ===
            MetricsManager.recordWheelTaskTrigger("success");

            // 任务执行成功后从Redis删除
            if (checkRedisAvailable()) {
                removeFromRedis(task.getTaskId());
            }
        } catch (Exception e) {
            log.error("Persistent task execution failed: taskId={}", task.getTaskId(), e);
            // === 埋点：记录任务触发失败 ===
            MetricsManager.recordWheelTaskTrigger("fail");

            // 任务执行失败也从Redis删除，避免重复执行
            if (checkRedisAvailable()) {
                removeFromRedis(task.getTaskId());
            }
        }
    }

    // ==================== 状态查询 ====================

    /**
     * 检查Redis是否可用（对外暴露）
     *
     * @return 是否可用
     */
    public boolean isRedisAvailable() {
        return redisAvailable.get();
    }

    /**
     * 获取Redis中的任务数量
     *
     * @return 任务数
     */
    public int getRedisTaskCount() {
        if (!checkRedisAvailable()) {
            return -1;
        }
        try {
            Long count = redisTemplate.opsForZSet().size(REDIS_KEY);
            return count != null ? count.intValue() : 0;
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * 强制同步本地任务到Redis
     */
    public void forceSyncToRedis() {
        if (!checkRedisAvailable()) {
            log.warn("Redis unavailable, cannot sync");
            return;
        }
        syncLocalTasksToRedis();
    }

    /**
     * 强制从Redis重新加载任务
     */
    public void forceReloadFromRedis() {
        loadedFromRedis.set(false);
        loadTasksFromRedis();
    }

    @Override
    public String toString() {
        return "PersistentTimeWheel{" +
                "redisAvailable=" + redisAvailable.get() +
                ", localTasks=" + taskRegistry.size() +
                '}';
    }
}
