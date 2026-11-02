package com.sparrow.scheduler.test.controller;

import com.sparrow.scheduler.sdk.executor.ExecutionResult;
import com.sparrow.scheduler.sdk.executor.JobExecutor;
import com.sparrow.scheduler.test.job.DataSyncJob;
import com.sparrow.scheduler.test.service.AdminApiClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

/**
 * 数据定时同步场景测试
 * <p>
 * 验证流程：
 * <ol>
 *   <li>调用 /setup 创建每分钟执行的定时任务（分片模式）</li>
 *   <li>调度中心每分钟触发，两个节点各处理一半数据</li>
 *   <li>调用 /stats 查看同步统计</li>
 *   <li>开启 /simulate-fail 验证失败重试与告警</li>
 * </ol>
 */
@Slf4j
@RestController
@RequestMapping("/api/test/sync")
@RequiredArgsConstructor
public class DataSyncTestController {

    private final DataSyncJob dataSyncJob;
    private final JobExecutor jobExecutor;
    private final AdminApiClient adminApiClient;

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    /**
     * 创建定时同步任务（每分钟执行，分片模式）
     */
    @PostMapping("/setup")
    public Map<String, Object> setupTask(@RequestBody(required = false) Map<String, Object> request) {
        String cronExpression = request != null && request.containsKey("cron") ?
                request.get("cron").toString() : "0 * * * * ?"; // 每分钟执行
        int shardCount = request != null && request.containsKey("shardCount") ?
                Integer.parseInt(request.get("shardCount").toString()) : 2;

        // 获取或创建执行器应用
        Long appId = adminApiClient.getAppIdByName("test-executor");
        if (appId == null) {
            appId = adminApiClient.createExecutorApp("test-executor", "测试执行器", "ROUND_ROBIN");
        }

        if (appId == null) {
            Map<String, Object> error = new HashMap<>();
            error.put("success", false);
            error.put("message", "无法获取或创建执行器应用，请确保调度中心已启动");
            return error;
        }

        // 构造任务配置
        Map<String, Object> taskConfig = new HashMap<>();
        taskConfig.put("taskName", "data-sync-job");
        taskConfig.put("taskType", "CRON");
        taskConfig.put("cronExpression", cronExpression);
        taskConfig.put("executorAppId", appId);
        taskConfig.put("routeStrategy", "ROUND_ROBIN");
        taskConfig.put("executeMode", "SHARDING");
        taskConfig.put("shardCount", shardCount);
        taskConfig.put("blockStrategy", "DISCARD");
        taskConfig.put("retryCount", 3);
        taskConfig.put("retryInterval", 10);
        taskConfig.put("timeoutSeconds", 60);
        taskConfig.put("status", 1);
        taskConfig.put("remark", "数据同步测试-每分钟执行-分片" + shardCount);

        Long taskId = adminApiClient.createTask(taskConfig);

        Map<String, Object> result = new HashMap<>();
        result.put("success", taskId != null);
        result.put("taskId", taskId);
        result.put("taskName", "data-sync-job");
        result.put("cronExpression", cronExpression);
        result.put("executeMode", "SHARDING");
        result.put("shardCount", shardCount);
        result.put("appId", appId);
        result.put("message", "任务已创建，每分钟执行，分片" + shardCount + "节点并行处理");

        log.info("[数据同步测试] 任务创建完成: taskId={}, cron={}, shardCount={}",
                taskId, cronExpression, shardCount);
        return result;
    }

    /**
     * 手动触发同步（本地直接执行，不经过调度中心）
     */
    @PostMapping("/trigger")
    public Map<String, Object> triggerSync(@RequestBody(required = false) Map<String, Object> request) {
        int shardIndex = request != null && request.containsKey("shardIndex") ?
                Integer.parseInt(request.get("shardIndex").toString()) : 0;
        int shardTotal = request != null && request.containsKey("shardTotal") ?
                Integer.parseInt(request.get("shardTotal").toString()) : 1;

        log.info("[数据同步测试] 手动触发: shard={}/{}", shardIndex, shardTotal);

        ExecutionResult result = jobExecutor.execute("data-sync-job", null, shardIndex, shardTotal, 60);

        Map<String, Object> response = new HashMap<>();
        response.put("success", result.isSuccess());
        response.put("result", result.getResult());
        response.put("costMs", result.getCostMs());
        response.put("message", result.isSuccess() ? "执行成功" : result.getErrorMsg());
        return response;
    }

    /**
     * 查询同步统计
     */
    @GetMapping("/stats")
    public Map<String, Object> getStats() {
        Map<String, Object> stats = new HashMap<>();
        stats.put("totalSyncCount", dataSyncJob.getTotalSyncCount());
        stats.put("successCount", dataSyncJob.getSuccessCount());
        stats.put("failCount", dataSyncJob.getFailCount());
        stats.put("retryCount", dataSyncJob.getRetryCount());
        stats.put("shard0Count", dataSyncJob.getShard0Count());
        stats.put("shard1Count", dataSyncJob.getShard1Count());
        stats.put("lastSyncTime", dataSyncJob.getLastSyncTime() != null ?
                dataSyncJob.getLastSyncTime().format(FMT) : null);
        stats.put("lastSyncNode", dataSyncJob.getLastSyncNode());
        stats.put("simulateFail", dataSyncJob.isSimulateFail());
        return stats;
    }

    /**
     * 开关：模拟同步失败
     */
    @PostMapping("/simulate-fail")
    public Map<String, Object> simulateFail(@RequestBody Map<String, Object> request) {
        boolean enabled = Boolean.parseBoolean(request.getOrDefault("enabled", "false").toString());
        dataSyncJob.setSimulateFail(enabled);
        Map<String, Object> result = new HashMap<>();
        result.put("simulateFail", enabled);
        result.put("message", enabled ?
                "已开启失败模拟，下次同步将抛出异常（验证重试与告警）" :
                "已关闭失败模拟");
        return result;
    }

    /**
     * 重置统计
     */
    @PostMapping("/reset")
    public Map<String, Object> reset() {
        dataSyncJob.resetStats();
        Map<String, Object> result = new HashMap<>();
        result.put("message", "统计已重置");
        return result;
    }
}
