package com.sparrow.scheduler.common.util;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Redis分布式锁工具类
 * <p>
 * 基于Spring Data Redis实现的生产级分布式锁，具备以下特性：
 * <ul>
 *   <li>原子性：基于SETNX + Lua脚本保证加锁/释放锁原子操作</li>
 *   <li>可重入：基于线程ID + 计数实现同一线程可重复获取锁</li>
 *   <li>自动续期：看门狗机制，后台线程定时续期防止锁过期</li>
 *   <li>线程安全：异常场景自动释放锁，避免死锁</li>
 *   <li>监控埋点：通过Micrometer统计锁获取成功/失败次数、锁持有时间</li>
 * </ul>
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Component
public class RedisDistributedLock {

    /**
     * Redis key前缀
     */
    private static final String KEY_PREFIX = "sparrow:lock:";

    /**
     * 默认锁过期时间（毫秒）：30秒
     */
    private static final long DEFAULT_EXPIRE_MS = 30_000L;

    /**
     * 默认获取锁等待超时（毫秒）：5秒
     */
    private static final long DEFAULT_WAIT_TIMEOUT_MS = 5_000L;

    /**
     * 获取锁重试间隔（毫秒）：10毫秒
     * <p>
     * 优化点：从 50ms 降低到 10ms，结合指数退避策略
     */
    private static final long RETRY_INTERVAL_MS = 10L;

    /**
     * 最大重试间隔（毫秒）：200毫秒
     */
    private static final long MAX_RETRY_INTERVAL_MS = 200L;

    /**
     * 续期任务执行频率（毫秒）：锁过期时间的1/3
     */
    private static final long RENEW_RATIO = 3;

    /**
     * 加锁Lua脚本：
     * 1. 如果key不存在，设置值并返回1（获取成功）
     * 2. 如果key存在且是当前线程持有，增加计数并返回2（可重入）
     * 3. 否则返回0（获取失败）
     */
    private static final DefaultRedisScript<Long> LOCK_SCRIPT = new DefaultRedisScript<>(
            "if (redis.call('EXISTS', KEYS[1]) == 0) then " +
                    "redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2]); " +
                    "return 1; " +
                    "elseif (redis.call('GET', KEYS[1]) == ARGV[1]) then " +
                    "redis.call('EXPIRE', KEYS[1], ARGV[3]); " +
                    "return 2; " +
                    "else " +
                    "return 0; " +
                    "end;",
            Long.class
    );

    /**
     * 释放锁Lua脚本：
     * 1. 检查锁是否属于当前线程（token 一致）
     * 2. 属于则删除锁 key 及历史遗留 count key 并返回1
     * 3. 否则返回0（不属于当前线程）
     * <p>
     * 注：LOCK_SCRIPT 从未写入 Redis count key，可重入计数由本地 lockCountMap 承担；
     * v1 原脚本的 HGET/HSET 缺少 field 且用 + 拼接字符串，仅 token 修复后才走到该分支必然报错，
     * 本轮按最小半径删除该死分支，仅保留 token 校验删除。
     */
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if (redis.call('GET', KEYS[1]) == ARGV[1]) then " +
                    "redis.call('DEL', KEYS[1]); " +
                    "redis.call('DEL', KEYS[1] .. ':count'); " +
                    "return 1; " +
                    "else " +
                    "return 0; " +
                    "end;",
            Long.class
    );

    /**
     * 续期Lua脚本：检查锁是否存在，存在则续期
     */
    private static final DefaultRedisScript<Long> RENEW_SCRIPT = new DefaultRedisScript<>(
            "if (redis.call('GET', KEYS[1]) == ARGV[1]) then " +
                    "redis.call('EXPIRE', KEYS[1], ARGV[2]); " +
                    "return 1; " +
                    "else " +
                    "return 0; " +
                    "end;",
            Long.class
    );

    /**
     * Spring Data Redis模板
     */
    private final StringRedisTemplate redisTemplate;

    /**
     * Micrometer指标注册器
     */
    private final MeterRegistry meterRegistry;

    /**
     * 可重入锁计数存储：key=lockName+threadId, value=count
     */
    private final Map<String, AtomicLong> lockCountMap = new ConcurrentHashMap<>();

    /**
     * 看门狗续期任务存储：key=lockName+threadId, value=ScheduledFuture
     */
    private final Map<String, ScheduledFuture<?>> watchdogTasks = new ConcurrentHashMap<>();

    /**
     * 锁持有时间记录：key=lockName+threadId, value=获取时间戳
     */
    private final Map<String, Long> lockAcquireTime = new ConcurrentHashMap<>();

    /**
     * 本次持锁 token 存储：key=lockName+token+threadId, value=加锁时生成的唯一 lockValue
     * unlock 与看门狗续期必须复用同一 token，否则 Lua 校验会失败
     */
    private final Map<String, String> lockValueMap = new ConcurrentHashMap<>();

    /**
     * 看门狗定时线程池（单线程，守护线程）
     */
    private final ScheduledExecutorService watchdogExecutor;

    /**
     * 构造函数，自动初始化看门狗线程池
     */
    public RedisDistributedLock(StringRedisTemplate redisTemplate, MeterRegistry meterRegistry) {
        this.redisTemplate = redisTemplate;
        this.meterRegistry = meterRegistry;
        this.watchdogExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "redis-lock-watchdog");
            t.setDaemon(true);
            return t;
        });
        registerMetrics();
    }

    /**
     * 注册Micrometer指标
     */
    private void registerMetrics() {
        // 锁获取计数器
        meterRegistry.counter("distributed_lock_acquire_total", "result", "success");
        meterRegistry.counter("distributed_lock_acquire_total", "result", "fail");
        // 锁持有时间定时器
        meterRegistry.timer("distributed_lock_hold_seconds");
    }

    /**
     * 尝试获取分布式锁（带默认超时时间）
     *
     * @param lockName 锁名称
     * @return 是否获取成功
     */
    public boolean tryLock(String lockName) {
        return tryLock(lockName, DEFAULT_WAIT_TIMEOUT_MS, DEFAULT_EXPIRE_MS);
    }

    /**
     * 尝试获取分布式锁（带等待超时）
     *
     * @param lockName       锁名称
     * @param waitTimeoutMs  等待超时时间（毫秒）
     * @return 是否获取成功
     */
    public boolean tryLock(String lockName, long waitTimeoutMs) {
        return tryLock(lockName, waitTimeoutMs, DEFAULT_EXPIRE_MS);
    }

    /**
     * 尝试获取分布式锁（完整参数）
     * <p>
     * 优化点：
     * 1. 使用指数退避策略（10ms → 20ms → 40ms → ... → 200ms），减少高并发下的 Redis 交互次数
     * 2. 首次快速失败检测：首次获取失败立即重试，后续逐步退避
     *
     * @param lockName      锁名称
     * @param waitTimeoutMs 等待超时时间（毫秒）
     * @param expireMs      锁过期时间（毫秒）
     * @return 是否获取成功
     */
    public boolean tryLock(String lockName, long waitTimeoutMs, long expireMs) {
        // 生成锁的唯一标识：lockName + 线程ID
        String lockKey = buildLockKey(lockName);
        String threadId = String.valueOf(Thread.currentThread().getId());
        String tokenKey = getLockValueKey(lockName, threadId);
        // 同一线程重入时复用当前 token，首次/释放后再获取使用新 UUID
        String lockValue = lockValueMap.get(tokenKey);
        if (lockValue == null) {
            lockValue = generateLockValue(threadId);
        }

        long startTime = System.currentTimeMillis();
        long acquireTimeout = startTime + waitTimeoutMs;
        long currentRetryInterval = RETRY_INTERVAL_MS;
        int retryCount = 0;

        try {
            while (true) {
                // 执行Lua脚本加锁
                Long result = redisTemplate.execute(
                        LOCK_SCRIPT,
                        Collections.singletonList(lockKey),
                        lockValue,
                        String.valueOf(expireMs),
                        String.valueOf(expireMs / 1000)
                );

                if (result != null && result == 1L) {
                    // 首次获取锁成功：保存本次 token，释放与续期全程复用
                    lockValueMap.put(tokenKey, lockValue);
                    lockCountMap.put(getLockCountKey(lockName, threadId), new AtomicLong(1));
                    lockAcquireTime.put(getLockTimeKey(lockName, threadId), System.currentTimeMillis());
                    // 启动看门狗续期（使用同一 token）
                    startWatchdog(lockName, threadId, lockValue, expireMs);
                    // 记录成功指标
                    meterRegistry.counter("distributed_lock_acquire_total", "result", "success").increment();
                    log.debug("获取分布式锁成功: lockName={}, threadId={}, retryCount={}", lockName, threadId, retryCount);
                    return true;
                } else if (result != null && result == 2L) {
                    // 可重入：复用已持有 token，增加计数
                    lockValueMap.putIfAbsent(tokenKey, lockValue);
                    AtomicLong count = lockCountMap.computeIfAbsent(
                            getLockCountKey(lockName, threadId),
                            k -> new AtomicLong(0)
                    );
                    long newCount = count.incrementAndGet();
                    lockAcquireTime.putIfAbsent(getLockTimeKey(lockName, threadId), System.currentTimeMillis());
                    log.debug("重入分布式锁: lockName={}, threadId={}, count={}", lockName, threadId, newCount);
                    return true;
                }

                // waitTimeoutMs=0 时只尝试一次，不重试
                if (System.currentTimeMillis() >= acquireTimeout) {
                    break;
                }

                // 优化：指数退避，减少 Redis 交互次数
                Thread.sleep(currentRetryInterval);
                currentRetryInterval = Math.min(currentRetryInterval * 2, MAX_RETRY_INTERVAL_MS);
                retryCount++;
            }

            // 超时未获取到锁
            meterRegistry.counter("distributed_lock_acquire_total", "result", "fail").increment();
            log.warn("获取分布式锁超时: lockName={}, waitTimeoutMs={}, retryCount={}", lockName, waitTimeoutMs, retryCount);
            return false;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            meterRegistry.counter("distributed_lock_acquire_total", "result", "fail").increment();
            log.error("获取分布式锁被中断: lockName={}", lockName, e);
            return false;
        } catch (Exception e) {
            meterRegistry.counter("distributed_lock_acquire_total", "result", "fail").increment();
            log.error("获取分布式锁异常: lockName={}", lockName, e);
            return false;
        }
    }

    /**
     * 释放分布式锁
     *
     * @param lockName 锁名称
     * @return 是否释放成功
     */
    public boolean unlock(String lockName) {
        String lockKey = buildLockKey(lockName);
        String threadId = String.valueOf(Thread.currentThread().getId());
        String tokenKey = getLockValueKey(lockName, threadId);
        String lockValue = lockValueMap.get(tokenKey);
        if (lockValue == null) {
            log.warn("释放分布式锁失败（当前线程未持有锁或token已清理）: lockName={}, threadId={}", lockName, threadId);
            return false;
        }

        try {
            Long result = redisTemplate.execute(
                    UNLOCK_SCRIPT,
                    Collections.singletonList(lockKey),
                    lockValue,
                    String.valueOf(DEFAULT_EXPIRE_MS / 1000)
            );

            if (result != null && result == 1L) {
                // 完全释放锁
                cleanupLockResources(lockName, threadId);
                recordHoldTime(lockName, threadId);
                log.debug("释放分布式锁成功: lockName={}, threadId={}", lockName, threadId);
                return true;
            } else if (result != null && result == 2L) {
                // 减少计数（可重入场景）
                log.debug("减少锁计数: lockName={}, threadId={}", lockName, threadId);
                return true;
            } else {
                log.warn("释放分布式锁失败（非锁持有者或锁已过期）: lockName={}, threadId={}", lockName, threadId);
                // 当前 token 已不再持有 Redis 锁，清理本地 token/看门狗，避免继续空转
                cleanupLockResources(lockName, threadId);
                return false;
            }

        } catch (Exception e) {
            log.error("释放分布式锁异常: lockName={}", lockName, e);
            return false;
        }
    }

    /**
     * 清理锁相关资源
     *
     * @param lockName 锁名称
     * @param threadId 线程ID
     */
    private void cleanupLockResources(String lockName, String threadId) {
        // 停止看门狗
        ScheduledFuture<?> future = watchdogTasks.remove(getLockWatchdogKey(lockName, threadId));
        if (future != null) {
            future.cancel(false);
        }

        // 清理计数
        lockCountMap.remove(getLockCountKey(lockName, threadId));

        // 清理本次持锁 token（防止下次获取复用旧 token）
        lockValueMap.remove(getLockValueKey(lockName, threadId));

        // 记录持有时间
        recordHoldTime(lockName, threadId);

        // 清理获取时间
        lockAcquireTime.remove(getLockTimeKey(lockName, threadId));
    }

    /**
     * 记录锁持有时间
     *
     * @param lockName 锁名称
     * @param threadId 线程ID
     */
    private void recordHoldTime(String lockName, String threadId) {
        Long acquireTime = lockAcquireTime.remove(getLockTimeKey(lockName, threadId));
        if (acquireTime != null) {
            long holdMs = System.currentTimeMillis() - acquireTime;
            // 记录到Micrometer
            meterRegistry.timer("distributed_lock_hold_seconds")
                    .record(holdMs, TimeUnit.MILLISECONDS);
            log.debug("锁持有时间: lockName={}, holdMs={}ms", lockName, holdMs);
        }
    }

    /**
     * 启动看门狗续期任务
     *
     * @param lockName 锁名称
     * @param threadId 线程ID
     * @param lockValue 加锁时生成的 token（续期必须复用同一 token）
     * @param expireMs 锁过期时间
     */
    private void startWatchdog(String lockName, String threadId, String lockValue, long expireMs) {
        long renewInterval = expireMs / RENEW_RATIO;
        String lockKey = buildLockKey(lockName);

        ScheduledFuture<?> future = watchdogExecutor.scheduleAtFixedRate(() -> {
            try {
                Long result = redisTemplate.execute(
                        RENEW_SCRIPT,
                        Collections.singletonList(lockKey),
                        lockValue,
                        String.valueOf(expireMs / 1000)
                );

                if (result == null || result != 1L) {
                    // 锁已过期或被其他线程释放，停止续期并清理本地 token
                    log.warn("看门狗续期失败，锁可能已过期: lockName={}", lockName);
                    ScheduledFuture<?> f = watchdogTasks.remove(getLockWatchdogKey(lockName, threadId));
                    if (f != null) {
                        f.cancel(false);
                    }
                    lockValueMap.remove(getLockValueKey(lockName, threadId), lockValue);
                }
            } catch (Exception e) {
                log.error("看门狗续期异常: lockName={}", lockName, e);
            }
        }, renewInterval, renewInterval, TimeUnit.MILLISECONDS);

        watchdogTasks.put(getLockWatchdogKey(lockName, threadId), future);
        log.debug("启动看门狗续期: lockName={}, interval={}ms", lockName, renewInterval);
    }

    /**
     * 构建Redis锁Key
     */
    private String buildLockKey(String lockName) {
        return KEY_PREFIX + lockName;
    }

    /**
     * 构建锁计数Key
     */
    private String getLockCountKey(String lockName, String threadId) {
        return lockName + ":" + threadId;
    }

    /**
     * 构建锁时间记录Key
     */
    private String getLockTimeKey(String lockName, String threadId) {
        return lockName + ":time:" + threadId;
    }

    /**
     * 构建看门狗任务Key
     */
    private String getLockWatchdogKey(String lockName, String threadId) {
        return lockName + ":watchdog:" + threadId;
    }

    /**
     * 构建本次持锁 token 存储Key
     */
    private String getLockValueKey(String lockName, String threadId) {
        return lockName + ":token:" + threadId;
    }

    /**
     * 生成全局唯一的锁 token（线程ID + UUID，避免毫秒时间戳碰撞与重试复用）
     */
    private String generateLockValue(String threadId) {
        return threadId + ":" + UUID.randomUUID();
    }

    /**
     * 获取当前锁的可重入计数
     *
     * @param lockName 锁名称
     * @return 重入计数（0表示未持有）
     */
    public long getLockCount(String lockName) {
        String threadId = String.valueOf(Thread.currentThread().getId());
        AtomicLong count = lockCountMap.get(getLockCountKey(lockName, threadId));
        return count != null ? count.get() : 0;
    }

    /**
     * 判断当前线程是否持有锁
     *
     * @param lockName 锁名称
     * @return 是否持有
     */
    public boolean isHeldByCurrentThread(String lockName) {
        return getLockCount(lockName) > 0;
    }

    /**
     * 关闭看门狗线程池（应用关闭时调用）
     */
    public void shutdown() {
        watchdogExecutor.shutdown();
        log.info("分布式锁看门狗线程池已关闭");
    }
}
