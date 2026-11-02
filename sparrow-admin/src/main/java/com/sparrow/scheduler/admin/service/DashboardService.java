package com.sparrow.scheduler.admin.service;

import java.util.List;
import java.util.Map;

/**
 * 仪表盘统计服务接口
 */
public interface DashboardService {

    /**
     * 获取统计卡片数据
     */
    Map<String, Object> getStatCards();

    /**
     * 近7天任务执行趋势
     */
    Map<String, Object> getTaskExecutionTrend();

    /**
     * 近24小时延时消息触发趋势
     */
    Map<String, Object> getDelayMessageTrend();

    /**
     * 任务执行成功率占比
     */
    Map<String, Object> getTaskSuccessRate();

    /**
     * 执行器节点状态分布
     */
    Map<String, Object> getExecutorNodeDistribution();

    /**
     * 最近执行日志
     */
    List<Map<String, Object>> getRecentLogs(int limit);
}
