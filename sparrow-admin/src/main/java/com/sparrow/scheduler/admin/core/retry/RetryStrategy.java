package com.sparrow.scheduler.admin.core.retry;

import lombok.extern.slf4j.Slf4j;

/**
 * 重试策略工具类
 * <p>
 * 实现指数退避重试策略：
 * 首次失败后间隔baseDelayMs，后续每次翻倍，直到达到最大重试次数
 * <p>
 * 计算公式：nextDelay = baseDelayMs * (2 ^ retryCount)
 * 例如：baseDelayMs=10000（10秒）
 * - 第1次重试：10秒
 * - 第2次重试：20秒
 * - 第3次重试：40秒
 * - 第4次重试：80秒
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
public final class RetryStrategy {

    /**
     * 默认基础延时时间（毫秒）- 10秒
     */
    public static final long DEFAULT_BASE_DELAY_MS = 10_000L;

    /**
     * 默认最大延时时间（毫秒）- 10分钟
     */
    public static final long DEFAULT_MAX_DELAY_MS = 600_000L;

    /**
     * 最大重试次数上限
     */
    public static final int MAX_RETRY_LIMIT = 10;

    private RetryStrategy() {
    }

    /**
     * 计算下次重试的延时时间（毫秒）
     *
     * @param retryCount 当前重试次数（从0开始）
     * @return 下次重试延时时间（毫秒）
     */
    public static long calculateNextDelayMs(int retryCount) {
        return calculateNextDelayMs(retryCount, DEFAULT_BASE_DELAY_MS, DEFAULT_MAX_DELAY_MS);
    }

    /**
     * 计算下次重试的延时时间（毫秒）
     *
     * @param retryCount  当前重试次数（从0开始）
     * @param baseDelayMs 基础延时时间（毫秒）
     * @return 下次重试延时时间（毫秒）
     */
    public static long calculateNextDelayMs(int retryCount, long baseDelayMs) {
        return calculateNextDelayMs(retryCount, baseDelayMs, DEFAULT_MAX_DELAY_MS);
    }

    /**
     * 计算下次重试的延时时间（毫秒）
     *
     * @param retryCount  当前重试次数（从0开始）
     * @param baseDelayMs 基础延时时间（毫秒）
     * @param maxDelayMs  最大延时时间（毫秒）
     * @return 下次重试延时时间（毫秒）
     */
    public static long calculateNextDelayMs(int retryCount, long baseDelayMs, long maxDelayMs) {
        if (retryCount < 0) {
            retryCount = 0;
        }

        // 指数退避计算：baseDelay * 2^retryCount
        long delayMs = baseDelayMs * (1L << Math.min(retryCount, 62));

        // 防止溢出
        if (delayMs <= 0) {
            delayMs = Long.MAX_VALUE;
        }

        // 限制最大延时时间
        delayMs = Math.min(delayMs, maxDelayMs);

        log.debug("Calculate retry delay: retryCount={}, baseDelay={}ms, nextDelay={}ms",
                retryCount, baseDelayMs, delayMs);

        return delayMs;
    }

    /**
     * 判断是否可以重试
     *
     * @param retryCount 当前重试次数
     * @param maxRetry   最大重试次数
     * @return 是否可以重试
     */
    public static boolean canRetry(int retryCount, int maxRetry) {
        return retryCount < maxRetry;
    }

    /**
     * 判断是否达到最大重试次数
     *
     * @param retryCount 当前重试次数
     * @param maxRetry   最大重试次数
     * @return 是否已达到
     */
    public static boolean isMaxRetryReached(int retryCount, int maxRetry) {
        return retryCount >= maxRetry;
    }

    /**
     * 格式化重试延时时间为可读字符串
     *
     * @param delayMs 延时时间（毫秒）
     * @return 可读字符串
     */
    public static String formatDelay(long delayMs) {
        if (delayMs < 1000) {
            return delayMs + "ms";
        } else if (delayMs < 60_000) {
            return String.format("%.1fs", delayMs / 1000.0);
        } else if (delayMs < 3_600_000) {
            return String.format("%.1fm", delayMs / 60_000.0);
        } else {
            return String.format("%.1fh", delayMs / 3_600_000.0);
        }
    }

    /**
     * 创建重试结果
     *
     * @param retryCount 当前重试次数
     * @param maxRetry   最大重试次数
     * @return 重试结果
     */
    public static RetryResult createResult(int retryCount, int maxRetry) {
        boolean canRetry = canRetry(retryCount, maxRetry);
        long nextDelayMs = canRetry ? calculateNextDelayMs(retryCount) : 0;
        return new RetryResult(canRetry, nextDelayMs, retryCount);
    }

    /**
     * 重试结果
     */
    public static class RetryResult {

        private final boolean canRetry;
        private final long nextDelayMs;
        private final int currentRetryCount;

        public RetryResult(boolean canRetry, long nextDelayMs, int currentRetryCount) {
            this.canRetry = canRetry;
            this.nextDelayMs = nextDelayMs;
            this.currentRetryCount = currentRetryCount;
        }

        /**
         * 是否可以重试
         */
        public boolean isCanRetry() {
            return canRetry;
        }

        /**
         * 下次重试延时时间（毫秒）
         */
        public long getNextDelayMs() {
            return nextDelayMs;
        }

        /**
         * 当前重试次数
         */
        public int getCurrentRetryCount() {
            return currentRetryCount;
        }

        @Override
        public String toString() {
            return "RetryResult{" +
                    "canRetry=" + canRetry +
                    ", nextDelayMs=" + nextDelayMs +
                    ", currentRetryCount=" + currentRetryCount +
                    '}';
        }
    }
}
