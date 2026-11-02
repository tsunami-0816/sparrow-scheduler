package com.sparrow.scheduler.test.job;

import com.sparrow.scheduler.sdk.annotation.SparrowJob;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 数据定时同步场景测试任务
 * <p>
 * 验证点：
 * <ul>
 *   <li>每分钟执行的定时任务</li>
 *   <li>分片模式：两个节点并行处理，各处理一半数据</li>
 *   <li>失败重试与告警</li>
 * </ul>
 */
@Slf4j
@Component
public class DataSyncJob {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final int TOTAL_RECORDS = 100;

    // 同步统计
    private final AtomicInteger totalSyncCount = new AtomicInteger(0);
    private final AtomicInteger shard0Count = new AtomicInteger(0);
    private final AtomicInteger shard1Count = new AtomicInteger(0);
    private final AtomicInteger successCount = new AtomicInteger(0);
    private final AtomicInteger failCount = new AtomicInteger(0);
    private final AtomicInteger retryCount = new AtomicInteger(0);
    private volatile LocalDateTime lastSyncTime;
    private volatile String lastSyncNode;

    /** 是否模拟同步失败 */
    private volatile boolean simulateFail = false;

    /** 失败次数计数（用于间歇性失败） */
    private final AtomicInteger failCounter = new AtomicInteger(0);

    /**
     * 数据同步任务（支持分片）
     * <p>
     * 分片模式下，调度中心会调用每个执行器节点并传入不同的 shardIndex。
     * 节点0处理前50条，节点1处理后50条。
     */
    @SparrowJob(name = "data-sync-job", description = "数据定时同步-分片模式")
    public String syncData(String param, int shardIndex, int shardTotal) {
        String node = System.getProperty("node.name", "unknown");
        String time = LocalDateTime.now().format(FMT);

        log.info("[数据同步] ========== 开始执行 ==========");
        log.info("[数据同步] 节点: {}, 分片: {}/{}, 时间: {}", node, shardIndex, shardTotal, time);

        // 检查是否模拟失败
        if (simulateFail) {
            failCount.incrementAndGet();
            retryCount.incrementAndGet();
            log.error("[数据同步] 模拟失败！节点: {}, 分片: {}, 重试次数: {}", node, shardIndex, retryCount.get());
            throw new RuntimeException("数据同步模拟失败: 节点=" + node + ", 分片=" + shardIndex);
        }

        // 计算当前分片需要处理的数据范围
        int start = (TOTAL_RECORDS / shardTotal) * shardIndex + 1;
        int end = (shardIndex == shardTotal - 1) ? TOTAL_RECORDS : (TOTAL_RECORDS / shardTotal) * (shardIndex + 1);

        // 模拟批量数据同步
        List<Integer> syncedRecords = new ArrayList<>();
        for (int i = start; i <= end; i++) {
            syncedRecords.add(i);
        }

        int syncCount = syncedRecords.size();
        totalSyncCount.addAndGet(syncCount);

        // 分片统计
        if (shardIndex == 0) {
            shard0Count.addAndGet(syncCount);
        } else if (shardIndex == 1) {
            shard1Count.addAndGet(syncCount);
        }

        successCount.incrementAndGet();
        lastSyncTime = LocalDateTime.now();
        lastSyncNode = node;

        log.info("[数据同步] 同步完成: 节点={}, 分片={}/{}, 同步范围=[{}-{}], 同步数量={}",
                node, shardIndex, shardTotal, start, end, syncCount);
        log.info("[数据同步] 累计统计: 总数={}, 成功={}, 失败={}, 重试={}",
                totalSyncCount.get(), successCount.get(), failCount.get(), retryCount.get());
        log.info("[数据同步] ========== 执行结束 ==========");

        return String.format("success: node=%s, shard=%d/%d, syncCount=%d, range=[%d-%d]",
                node, shardIndex, shardTotal, syncCount, start, end);
    }

    /**
     * 必失败任务（用于验证重试和告警）
     */
    @SparrowJob(name = "data-sync-fail-job", description = "数据同步-必失败任务(测试重试告警)")
    public String syncDataAlwaysFail() {
        String node = System.getProperty("node.name", "unknown");
        failCount.incrementAndGet();
        retryCount.incrementAndGet();
        log.error("[数据同步] 必失败任务触发: node={}, retryCount={}", node, retryCount.get());
        throw new RuntimeException("数据同步必失败: 用于验证重试和告警机制");
    }

    // ==================== 统计与控制方法 ====================

    public void setSimulateFail(boolean flag) {
        this.simulateFail = flag;
        log.info("[数据同步] 失败模拟: {}", flag ? "已开启" : "已关闭");
    }

    public boolean isSimulateFail() {
        return simulateFail;
    }

    public int getTotalSyncCount() {
        return totalSyncCount.get();
    }

    public int getSuccessCount() {
        return successCount.get();
    }

    public int getFailCount() {
        return failCount.get();
    }

    public int getRetryCount() {
        return retryCount.get();
    }

    public LocalDateTime getLastSyncTime() {
        return lastSyncTime;
    }

    public String getLastSyncNode() {
        return lastSyncNode;
    }

    public int getShard0Count() {
        return shard0Count.get();
    }

    public int getShard1Count() {
        return shard1Count.get();
    }

    public void resetStats() {
        totalSyncCount.set(0);
        shard0Count.set(0);
        shard1Count.set(0);
        successCount.set(0);
        failCount.set(0);
        retryCount.set(0);
        lastSyncTime = null;
        lastSyncNode = null;
        simulateFail = false;
        log.info("[数据同步] 统计已重置");
    }
}
