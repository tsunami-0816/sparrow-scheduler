package com.sparrow.scheduler.common.util;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

/**
 * RedisDistributedLock 单元测试：验证 T-01 token 全程复用、看门狗续期与本地资源清理。
 * 使用 Mockito mock StringRedisTemplate，不连接真实 Redis/MySQL。
 */
@ExtendWith(MockitoExtension.class)
class RedisDistributedLockTest {

    private static final String LOCK_NAME = "unit-test-lock";

    @Mock
    private StringRedisTemplate redisTemplate;

    private SimpleMeterRegistry meterRegistry;
    private RedisDistributedLock lock;
    private final List<RedisCall> calls = new ArrayList<>();

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        lock = new RedisDistributedLock(redisTemplate, meterRegistry);
        calls.clear();
    }

    @AfterEach
    void tearDown() {
        lock.shutdown();
        meterRegistry.close();
    }

    /**
     * 按脚本类型返回可控结果并记录所有调用参数。
     * LOCK_SCRIPT 含 SET；UNLOCK_SCRIPT 含 DEL/HSET；RENEW_SCRIPT 含 GET+EXPIRE。
     */
    private void stubRedis(Long lockResult, Long unlockResult, Long renewResult) {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(Object[].class)))
                .thenAnswer(invocation -> {
                    RedisScript<?> script = invocation.getArgument(0);
                    List<?> keys = invocation.getArgument(1);
                    Object[] all = invocation.getArguments();
                    Object[] args;
                    if (all.length == 3 && all[2] instanceof Object[]) {
                        args = (Object[]) all[2];
                    } else {
                        args = Arrays.copyOfRange(all, 2, all.length);
                    }
                    String scriptText = script.getScriptAsString();
                    String type;
                    if (scriptText.contains("'SET'")) {
                        type = "LOCK";
                    } else if (scriptText.contains("'DEL'")) {
                        type = "UNLOCK";
                    } else {
                        type = "RENEW";
                    }
                    String key = keys.isEmpty() ? "" : String.valueOf(keys.get(0));
                    String token = args.length > 0 ? String.valueOf(args[0]) : "";
                    calls.add(new RedisCall(type, key, token, scriptText));
                    if ("LOCK".equals(type)) {
                        return lockResult;
                    }
                    if ("UNLOCK".equals(type)) {
                        return unlockResult;
                    }
                    return renewResult;
                });
    }

    private RedisCall firstCall(String type) {
        return calls.stream().filter(c -> type.equals(c.type)).findFirst().orElse(null);
    }

    private RedisCall lastCall(String type) {
        RedisCall found = null;
        for (RedisCall c : calls) {
            if (type.equals(c.type)) {
                found = c;
            }
        }
        return found;
    }

    private void awaitCall(String type, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (firstCall(type) != null) {
                return;
            }
            Thread.sleep(10);
        }
    }

    @Test
    void acquireSavesUniqueTokenAndUnlockReusesSameToken() {
        stubRedis(1L, 1L, 1L);

        assertTrue(lock.tryLock(LOCK_NAME, 0, 30_000L));
        assertEquals(1L, lock.getLockCount(LOCK_NAME));
        assertTrue(lock.isHeldByCurrentThread(LOCK_NAME));

        assertTrue(lock.unlock(LOCK_NAME));
        assertEquals(0L, lock.getLockCount(LOCK_NAME));

        RedisCall lockCall = firstCall("LOCK");
        RedisCall unlockCall = firstCall("UNLOCK");
        assertTrue(lockCall != null && lockCall.token.contains(":"));
        assertTrue(unlockCall != null);
        assertEquals(lockCall.key, unlockCall.key);
        assertEquals(lockCall.token, unlockCall.token, "unlock 必须复用加锁时的 token");
        assertTrue(unlockCall.scriptText.contains("KEYS[1] .. ':count'"),
                "UNLOCK_SCRIPT 必须用 Lua 字符串拼接 .. 构造 count key（不能用 + 做算术）");
    }

    @Test
    void secondUnlockAfterReleaseDoesNotCallRedis() {
        stubRedis(1L, 1L, 1L);

        assertTrue(lock.tryLock(LOCK_NAME, 0, 30_000L));
        assertTrue(lock.unlock(LOCK_NAME));
        int afterFirstUnlock = calls.size();

        assertFalse(lock.unlock(LOCK_NAME), "已释放后再次 unlock 应返回 false");
        assertEquals(afterFirstUnlock, calls.size(), "无本地 token 时不应再调用 Redis 删除他人锁");
    }

    @Test
    void unlockReturningZeroCleansLocalTokenAndResources() {
        stubRedis(1L, 0L, 1L);

        assertTrue(lock.tryLock(LOCK_NAME, 0, 30_000L));
        assertFalse(lock.unlock(LOCK_NAME), "Redis 判定非持有者时 unlock 应返回 false");
        int afterFailedUnlock = calls.size();

        assertFalse(lock.unlock(LOCK_NAME), "本地 token 应已清理，后续 unlock 返回 false");
        assertEquals(afterFailedUnlock, calls.size());
        assertEquals(0L, lock.getLockCount(LOCK_NAME));
    }

    @Test
    void watchdogRenewUsesSameTokenAsAcquire() throws InterruptedException {
        stubRedis(1L, 1L, 1L);

        assertTrue(lock.tryLock(LOCK_NAME, 0, 120L));
        awaitCall("RENEW", 1500L);
        RedisCall lockCall = firstCall("LOCK");
        RedisCall renewCall = firstCall("RENEW");
        assertTrue(lockCall != null && renewCall != null, "看门狗应按 lease/3 触发续期");
        assertEquals(lockCall.token, renewCall.token, "看门狗续期必须复用加锁 token");
        assertEquals(lockCall.key, renewCall.key);

        assertTrue(lock.unlock(LOCK_NAME));
    }

    @Test
    void watchdogRenewFailureClearsTokenAndStops() throws InterruptedException {
        stubRedis(1L, 1L, 0L);

        assertTrue(lock.tryLock(LOCK_NAME, 0, 120L));
        awaitCall("RENEW", 1500L);
        assertTrue(firstCall("RENEW") != null);
        Thread.sleep(120L);
        int afterRenewFailure = calls.size();

        assertFalse(lock.unlock(LOCK_NAME), "续期失败后本地 token 应被清理");
        assertEquals(afterRenewFailure, calls.size(), "续期失败清理后 unlock 不应再调用 Redis");
    }

    @Test
    void reacquireAfterReleaseGeneratesFreshToken() {
        stubRedis(1L, 1L, 1L);

        assertTrue(lock.tryLock(LOCK_NAME, 0, 30_000L));
        assertTrue(lock.unlock(LOCK_NAME));
        String firstToken = firstCall("LOCK").token;

        assertTrue(lock.tryLock(LOCK_NAME, 0, 30_000L));
        String secondToken = lastCall("LOCK").token;
        assertNotEquals(firstToken, secondToken, "释放后再次加锁必须生成新 token，不得复用旧值");
        assertTrue(lock.unlock(LOCK_NAME));
    }

    @Test
    void failedTryLockDoesNotPolluteTokenMap() {
        stubRedis(0L, 1L, 1L);

        assertFalse(lock.tryLock(LOCK_NAME, 0, 30_000L));
        assertEquals(1, calls.size());
        assertFalse(lock.isHeldByCurrentThread(LOCK_NAME));
        assertFalse(lock.unlock(LOCK_NAME), "加锁失败不应留下本地 token");
        assertEquals(1, calls.size(), "加锁失败后 unlock 不应调用 Redis");
    }

    private static final class RedisCall {
        final String type;
        final String key;
        final String token;
        final String scriptText;

        RedisCall(String type, String key, String token, String scriptText) {
            this.type = type;
            this.key = key;
            this.token = token;
            this.scriptText = scriptText;
        }
    }
}
