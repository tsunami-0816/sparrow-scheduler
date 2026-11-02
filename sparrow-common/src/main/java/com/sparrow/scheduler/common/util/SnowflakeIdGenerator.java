package com.sparrow.scheduler.common.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 雪花算法ID生成器
 * <p>
 * 基于Twitter雪花算法实现的分布式唯一ID生成器。
 * <p>
 * ID结构：1位符号位(0) + 41位时间戳 + 5位数据中心ID + 5位工作机器ID + 12位序列号
 * <ul>
 *   <li>时间戳：支持约69年</li>
 *   <li>数据中心ID：支持0-31</li>
 *   <li>工作机器ID：支持0-31</li>
 *   <li>序列号：支持0-4095，同一毫秒内可生成4096个ID</li>
 * </ul>
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Component
public class SnowflakeIdGenerator {

    /**
     * 初始时间戳（2024-01-01 00:00:00）
     */
    private static final long EPOCH = 1704067200000L;

    /**
     * 机器ID位数
     */
    private static final long WORKER_ID_BITS = 5L;

    /**
     * 数据中心ID位数
     */
    private static final long DATACENTER_ID_BITS = 5L;

    /**
     * 序列号位数
     */
    private static final long SEQUENCE_BITS = 12L;

    /**
     * 最大机器ID
     */
    private static final long MAX_WORKER_ID = ~(-1L << WORKER_ID_BITS);

    /**
     * 最大数据中心ID
     */
    private static final long MAX_DATACENTER_ID = ~(-1L << DATACENTER_ID_BITS);

    /**
     * 序列号掩码
     */
    private static final long SEQUENCE_MASK = ~(-1L << SEQUENCE_BITS);

    /**
     * 机器ID偏移量
     */
    private static final long WORKER_ID_SHIFT = SEQUENCE_BITS;

    /**
     * 数据中心ID偏移量
     */
    private static final long DATACENTER_ID_SHIFT = SEQUENCE_BITS + WORKER_ID_BITS;

    /**
     * 时间戳偏移量
     */
    private static final long TIMESTAMP_LEFT_SHIFT = SEQUENCE_BITS + WORKER_ID_BITS + DATACENTER_ID_BITS;

    /**
     * 工作机器ID
     */
    private final long workerId;

    /**
     * 数据中心ID
     */
    private final long datacenterId;

    /**
     * 当前毫秒内序列号
     */
    private long sequence = 0L;

    /**
     * 上次生成ID的时间戳
     */
    private long lastTimestamp = -1L;

    /**
     * 默认构造函数，使用默认机器ID(0)和数据中心ID(0)
     */
    public SnowflakeIdGenerator() {
        this(0L, 0L);
    }

    /**
     * 构造函数，指定工作机器ID
     *
     * @param workerId 工作机器ID (0-31)
     */
    public SnowflakeIdGenerator(long workerId) {
        this(workerId, 0L);
    }

    /**
     * 构造函数，指定工作机器ID和数据中心ID
     *
     * @param workerId     工作机器ID (0-31)
     * @param datacenterId 数据中心ID (0-31)
     */
    public SnowflakeIdGenerator(long workerId, long datacenterId) {
        if (workerId > MAX_WORKER_ID || workerId < 0) {
            throw new IllegalArgumentException("Worker ID can't be greater than " + MAX_WORKER_ID + " or less than 0");
        }
        if (datacenterId > MAX_DATACENTER_ID || datacenterId < 0) {
            throw new IllegalArgumentException("Datacenter ID can't be greater than " + MAX_DATACENTER_ID + " or less than 0");
        }
        this.workerId = workerId;
        this.datacenterId = datacenterId;
        log.info("SnowflakeIdGenerator initialized: workerId={}, datacenterId={}", workerId, datacenterId);
    }

    /**
     * 生成唯一ID（线程安全）
     *
     * @return 全局唯一ID
     */
    public synchronized long nextId() {
        long currentTimestamp = currentTimeMillis();

        if (currentTimestamp < lastTimestamp) {
            // 时钟回拨，等待到上次时间戳
            log.warn("Clock moved backwards. Refusing to generate id for {} milliseconds",
                    lastTimestamp - currentTimestamp);
            try {
                // 等待时钟追赶上
                long waitTime = lastTimestamp - currentTimestamp;
                Thread.sleep(waitTime);
                currentTimestamp = currentTimeMillis();
                if (currentTimestamp < lastTimestamp) {
                    // 仍然回拨，使用备用策略
                    currentTimestamp = lastTimestamp;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.error("Thread interrupted while waiting for clock", e);
            }
        }

        if (currentTimestamp == lastTimestamp) {
            // 同一毫秒内，序列号递增
            sequence = (sequence + 1) & SEQUENCE_MASK;
            if (sequence == 0) {
                // 序列号溢出，等待下一毫秒
                currentTimestamp = waitNextMillis(currentTimestamp);
            }
        } else {
            // 不同毫秒，序列号重置
            sequence = 0L;
        }

        lastTimestamp = currentTimestamp;

        // 组合ID
        return ((currentTimestamp - EPOCH) << TIMESTAMP_LEFT_SHIFT)
                | (datacenterId << DATACENTER_ID_SHIFT)
                | (workerId << WORKER_ID_SHIFT)
                | sequence;
    }

    /**
     * 生成ID（字符串形式）
     *
     * @return ID字符串
     */
    public String nextIdStr() {
        return String.valueOf(nextId());
    }

    /**
     * 解析ID获取时间戳
     *
     * @param id 雪花ID
     * @return 生成时间戳
     */
    public long parseTimestamp(long id) {
        return (id >> TIMESTAMP_LEFT_SHIFT) + EPOCH;
    }

    /**
     * 解析ID获取工作机器ID
     *
     * @param id 雪花ID
     * @return 工作机器ID
     */
    public long parseWorkerId(long id) {
        return (id >> WORKER_ID_SHIFT) & MAX_WORKER_ID;
    }

    /**
     * 解析ID获取数据中心ID
     *
     * @param id 雪花ID
     * @return 数据中心ID
     */
    public long parseDatacenterId(long id) {
        return (id >> DATACENTER_ID_SHIFT) & MAX_DATACENTER_ID;
    }

    /**
     * 解析ID获取序列号
     *
     * @param id 雪花ID
     * @return 序列号
     */
    public long parseSequence(long id) {
        return id & SEQUENCE_MASK;
    }

    /**
     * 等待到下一毫秒
     *
     * @param currentTimestamp 当前时间戳
     * @return 下一毫秒的时间戳
     */
    private long waitNextMillis(long currentTimestamp) {
        long timestamp = currentTimeMillis();
        while (timestamp <= currentTimestamp) {
            timestamp = currentTimeMillis();
        }
        return timestamp;
    }

    /**
     * 获取当前时间戳
     *
     * @return 当前时间戳（毫秒）
     */
    private long currentTimeMillis() {
        return System.currentTimeMillis();
    }

    /**
     * 获取工作机器ID
     *
     * @return 工作机器ID
     */
    public long getWorkerId() {
        return workerId;
    }

    /**
     * 获取数据中心ID
     *
     * @return 数据中心ID
     */
    public long getDatacenterId() {
        return datacenterId;
    }
}
