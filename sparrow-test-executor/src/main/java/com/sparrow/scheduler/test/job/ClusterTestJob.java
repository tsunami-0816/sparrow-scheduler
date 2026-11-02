package com.sparrow.scheduler.test.job;

import com.sparrow.scheduler.sdk.annotation.SparrowJob;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 集群验证测试任务
 * <p>
 * 提供多个 @SparrowJob 注解的测试方法，用于验证：
 * <ul>
 *   <li>集群下任务不重复执行</li>
 *   <li>节点故障自动接管</li>
 *   <li>分片广播模式</li>
 * </ul>
 *
 * @author Sparrow Scheduler Team
 */
@Slf4j
@Component
public class ClusterTestJob {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    private final AtomicInteger executeCount = new AtomicInteger(0);

    /**
     * 高频任务：每秒执行一次
     * <p>
     * 用于验证集群下同一时刻仅一个节点触发，无重复执行。
     */
    @SparrowJob(name = "cluster-test-second", description = "集群验证-秒级任务")
    public String executePerSecond() {
        int count = executeCount.incrementAndGet();
        String time = LocalDateTime.now().format(FMT);
        String node = System.getProperty("node.name", "unknown");
        log.info("[集群验证] 秒级任务执行: count={}, time={}, node={}", count, time, node);
        return String.format("success: count=%d, time=%s, node=%s", count, time, node);
    }

    /**
     * 分片任务：验证分片参数传递
     */
    @SparrowJob(name = "cluster-test-shard", description = "集群验证-分片任务")
    public String executeShard(String param, int shardIndex, int shardTotal) {
        String time = LocalDateTime.now().format(FMT);
        String node = System.getProperty("node.name", "unknown");
        log.info("[集群验证] 分片任务执行: param={}, shard={}/{}, time={}, node={}",
                param, shardIndex, shardTotal, time, node);
        return String.format("success: shard=%d/%d, time=%s", shardIndex, shardTotal, time);
    }

    /**
     * 慢任务：模拟耗时操作，用于验证阻塞策略
     */
    @SparrowJob(name = "cluster-test-slow", description = "集群验证-慢任务(3秒)")
    public String executeSlow() throws InterruptedException {
        String time = LocalDateTime.now().format(FMT);
        String node = System.getProperty("node.name", "unknown");
        log.info("[集群验证] 慢任务开始: time={}, node={}", time, node);
        Thread.sleep(3000);
        log.info("[集群验证] 慢任务结束: time={}, node={}", LocalDateTime.now().format(FMT), node);
        return "slow-job-done";
    }

    /**
     * 失败任务：用于验证重试机制
     */
    @SparrowJob(name = "cluster-test-fail", description = "集群验证-必失败任务")
    public String executeFail() {
        log.warn("[集群验证] 故障任务触发，即将抛出异常");
        throw new RuntimeException("集群验证-模拟业务异常");
    }

    public int getExecuteCount() {
        return executeCount.get();
    }

    public void resetCount() {
        executeCount.set(0);
    }
}
