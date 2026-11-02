package com.sparrow.scheduler.admin.core.log;

import com.baomidou.mybatisplus.extension.toolkit.Db;
import com.sparrow.scheduler.admin.entity.SchedulerTaskLog;
import com.sparrow.scheduler.admin.mapper.SchedulerTaskLogMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 异步日志写入器
 * <p>
 * 优化点：任务执行日志使用内存队列批量异步写入数据库
 * <ul>
 *   <li>调度线程调用 asyncSave() 将日志放入队列即返回，不阻塞调度</li>
 *   <li>后台线程从队列批量取出日志，使用 MyBatis-Plus Db.saveBatch 批量插入</li>
 *   <li>支持批量大小触发（BATCH_SIZE）和超时触发（FLUSH_INTERVAL_MS）</li>
 *   <li>队列满时降级为同步写入，避免内存溢出</li>
 *   <li>应用关闭时优雅 flush 剩余日志</li>
 * </ul>
 *
 * @author Sparrow Scheduler Team
 * @version 2.0.0
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AsyncLogWriter {

    private final SchedulerTaskLogMapper taskLogMapper;

    /**
     * 内存队列（有界，防止内存溢出）
     */
    private final LinkedBlockingQueue<SchedulerTaskLog> logQueue = new LinkedBlockingQueue<>(50_000);

    /**
     * 批量写入大小阈值
     */
    @Value("${sparrow.log.async.batch-size:200}")
    private int batchSize;

    /**
     * 刷新间隔（毫秒）：即使不足批量也定时刷新
     */
    @Value("${sparrow.log.async.flush-interval-ms:1000}")
    private long flushIntervalMs;

    /**
     * 后台写入线程
     */
    private Thread writerThread;

    /**
     * 运行状态
     */
    private volatile boolean running = false;

    /**
     * 统计指标
     */
    private final AtomicLong totalAccepted = new AtomicLong(0);
    private final AtomicLong totalWritten = new AtomicLong(0);
    private final AtomicLong totalDropped = new AtomicLong(0);
    private final AtomicLong totalFallbackSync = new AtomicLong(0);

    @PostConstruct
    public void init() {
        running = true;
        writerThread = new Thread(this::writeLoop, "async-log-writer");
        writerThread.setDaemon(true);
        writerThread.start();
        log.info("AsyncLogWriter started, batchSize={}, flushIntervalMs={}, queueCapacity=50000",
                batchSize, flushIntervalMs);
    }

    @PreDestroy
    public void shutdown() {
        log.info("AsyncLogWriter shutting down, remaining logs: {}", logQueue.size());
        running = false;
        // 唤醒写入线程处理剩余日志
        writerThread.interrupt();
        try {
            writerThread.join(10_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        // 最后再 flush 一次
        flushRemaining();
        log.info("AsyncLogWriter stopped, totalAccepted={}, totalWritten={}, totalDropped={}, fallbackSync={}",
                totalAccepted.get(), totalWritten.get(), totalDropped.get(), totalFallbackSync.get());
    }

    /**
     * 异步保存任务日志（非阻塞）
     * <p>
     * 队列满时降级为同步写入，避免日志丢失
     *
     * @param taskLog 任务日志
     */
    public void asyncSave(SchedulerTaskLog taskLog) {
        if (taskLog == null) {
            return;
        }
        totalAccepted.incrementAndGet();

        boolean offered = logQueue.offer(taskLog);
        if (!offered) {
            // 队列满，降级为同步写入
            totalFallbackSync.incrementAndGet();
            log.warn("Log queue full (size={}), fallback to sync save", logQueue.size());
            try {
                taskLogMapper.insert(taskLog);
                totalWritten.incrementAndGet();
            } catch (Exception e) {
                log.error("Fallback sync save failed", e);
                totalDropped.incrementAndGet();
            }
        }
    }

    /**
     * 后台写入循环
     */
    private void writeLoop() {
        List<SchedulerTaskLog> batch = new ArrayList<>(batchSize);
        long lastFlushTime = System.currentTimeMillis();

        while (running || !logQueue.isEmpty()) {
            try {
                // 阻塞获取第一条（最多等待 flushIntervalMs）
                SchedulerTaskLog first = logQueue.poll(flushIntervalMs, TimeUnit.MILLISECONDS);
                if (first != null) {
                    batch.add(first);
                }

                // 非阻塞收集更多日志，直到达到批量大小或队列空
                while (batch.size() < batchSize) {
                    SchedulerTaskLog item = logQueue.poll();
                    if (item == null) {
                        break;
                    }
                    batch.add(item);
                }

                // 触发批量写入的条件：达到批量大小 或 超时
                long now = System.currentTimeMillis();
                boolean sizeReached = batch.size() >= batchSize;
                boolean timeoutReached = !batch.isEmpty() && (now - lastFlushTime) >= flushIntervalMs;

                if (sizeReached || timeoutReached) {
                    flushBatch(batch);
                    batch.clear();
                    lastFlushTime = now;
                }
            } catch (InterruptedException e) {
                log.info("AsyncLogWriter thread interrupted, flushing remaining batch...");
                if (!batch.isEmpty()) {
                    flushBatch(batch);
                    batch.clear();
                }
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.error("Error in async log write loop", e);
                if (!batch.isEmpty()) {
                    // 批量写入失败，丢弃避免无限重试
                    totalDropped.addAndGet(batch.size());
                    batch.clear();
                }
            }
        }
    }

    /**
     * 批量写入数据库
     * <p>
     * 使用 MyBatis-Plus 的 Db.saveBatch() 静态工具，底层会重写为批量 SQL
     */
    private void flushBatch(List<SchedulerTaskLog> batch) {
        if (batch.isEmpty()) {
            return;
        }
        try {
            Db.saveBatch(batch, batch.size());
            totalWritten.addAndGet(batch.size());
            log.debug("Batch inserted {} logs, queueSize={}", batch.size(), logQueue.size());
        } catch (Exception e) {
            log.error("Batch insert failed, size={}, trying one by one", batch.size(), e);
            // 批量失败时降级为单条插入
            for (SchedulerTaskLog taskLog : batch) {
                try {
                    taskLogMapper.insert(taskLog);
                    totalWritten.incrementAndGet();
                } catch (Exception ex) {
                    totalDropped.incrementAndGet();
                    log.error("Single insert fallback failed: logId={}", taskLog.getLogId(), ex);
                }
            }
        }
    }

    /**
     * 关闭时 flush 剩余日志
     */
    private void flushRemaining() {
        List<SchedulerTaskLog> remaining = new ArrayList<>();
        logQueue.drainTo(remaining, batchSize);
        while (!remaining.isEmpty()) {
            flushBatch(remaining);
            remaining.clear();
            logQueue.drainTo(remaining, batchSize);
        }
    }

    /**
     * 获取队列当前大小
     */
    public int getQueueSize() {
        return logQueue.size();
    }

    /**
     * 获取统计信息
     */
    public String getStats() {
        return String.format("AsyncLogWriter{accepted=%d, written=%d, dropped=%d, fallbackSync=%d, queueSize=%d}",
                totalAccepted.get(), totalWritten.get(), totalDropped.get(),
                totalFallbackSync.get(), logQueue.size());
    }
}
