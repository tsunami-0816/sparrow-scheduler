package com.sparrow.scheduler.admin.controller;

import com.sparrow.scheduler.admin.service.DashboardService;
import com.sparrow.scheduler.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 仪表盘统计控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
@Tag(name = "仪表盘", description = "仪表盘数据统计接口")
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping("/stat-cards")
    @Operation(summary = "获取统计卡片数据")
    public Result<Map<String, Object>> getStatCards() {
        return Result.success(dashboardService.getStatCards());
    }

    @GetMapping("/task-trend")
    @Operation(summary = "近7天任务执行趋势")
    public Result<Map<String, Object>> getTaskTrend() {
        return Result.success(dashboardService.getTaskExecutionTrend());
    }

    @GetMapping("/delay-trend")
    @Operation(summary = "近24小时延时消息触发趋势")
    public Result<Map<String, Object>> getDelayTrend() {
        return Result.success(dashboardService.getDelayMessageTrend());
    }

    @GetMapping("/success-rate")
    @Operation(summary = "任务执行成功率占比")
    public Result<Map<String, Object>> getSuccessRate() {
        return Result.success(dashboardService.getTaskSuccessRate());
    }

    @GetMapping("/node-distribution")
    @Operation(summary = "执行器节点状态分布")
    public Result<Map<String, Object>> getNodeDistribution() {
        return Result.success(dashboardService.getExecutorNodeDistribution());
    }

    @GetMapping("/recent-logs")
    @Operation(summary = "最近执行日志")
    public Result<Object> getRecentLogs(
            @RequestParam(defaultValue = "10") int limit) {
        return Result.success(dashboardService.getRecentLogs(limit));
    }

    @GetMapping("/overview")
    @Operation(summary = "获取仪表盘全部数据（一次请求）")
    public Result<Map<String, Object>> getOverview() {
        Map<String, Object> overview = new java.util.HashMap<>();
        overview.put("statCards", dashboardService.getStatCards());
        overview.put("taskTrend", dashboardService.getTaskExecutionTrend());
        overview.put("delayTrend", dashboardService.getDelayMessageTrend());
        overview.put("successRate", dashboardService.getTaskSuccessRate());
        overview.put("nodeDistribution", dashboardService.getExecutorNodeDistribution());
        overview.put("recentLogs", dashboardService.getRecentLogs(10));
        return Result.success(overview);
    }
}
