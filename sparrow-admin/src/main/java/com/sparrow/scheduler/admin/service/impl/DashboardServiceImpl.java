package com.sparrow.scheduler.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sparrow.scheduler.admin.entity.DelayMessage;
import com.sparrow.scheduler.admin.entity.ExecutorNode;
import com.sparrow.scheduler.admin.entity.SchedulerTask;
import com.sparrow.scheduler.admin.entity.SchedulerTaskLog;
import com.sparrow.scheduler.admin.mapper.DelayMessageMapper;
import com.sparrow.scheduler.admin.mapper.ExecutorNodeMapper;
import com.sparrow.scheduler.admin.mapper.SchedulerTaskLogMapper;
import com.sparrow.scheduler.admin.mapper.SchedulerTaskMapper;
import com.sparrow.scheduler.admin.service.DashboardService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 仪表盘统计服务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DashboardServiceImpl implements DashboardService {

    private final SchedulerTaskMapper taskMapper;
    private final SchedulerTaskLogMapper logMapper;
    private final ExecutorNodeMapper nodeMapper;
    private final DelayMessageMapper delayMessageMapper;

    @Override
    public Map<String, Object> getStatCards() {
        Map<String, Object> result = new HashMap<>();

        // 任务统计
        Long taskTotal = taskMapper.selectCount(null);
        LambdaQueryWrapper<SchedulerTask> runningWrapper = new LambdaQueryWrapper<>();
        runningWrapper.eq(SchedulerTask::getStatus, 1);
        Long taskRunning = taskMapper.selectCount(runningWrapper);
        Long taskStopped = taskTotal - taskRunning;

        result.put("taskTotal", taskTotal);
        result.put("taskRunning", taskRunning);
        result.put("taskStopped", taskStopped);

        // 今日执行次数
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        LambdaQueryWrapper<SchedulerTaskLog> todayWrapper = new LambdaQueryWrapper<>();
        todayWrapper.ge(SchedulerTaskLog::getTriggerTime, todayStart);
        Long todayTotal = logMapper.selectCount(todayWrapper);

        LambdaQueryWrapper<SchedulerTaskLog> todaySuccessWrapper = new LambdaQueryWrapper<>();
        todaySuccessWrapper.ge(SchedulerTaskLog::getTriggerTime, todayStart)
                .eq(SchedulerTaskLog::getStatus, 1);
        Long todaySuccess = logMapper.selectCount(todaySuccessWrapper);

        LambdaQueryWrapper<SchedulerTaskLog> todayFailWrapper = new LambdaQueryWrapper<>();
        todayFailWrapper.ge(SchedulerTaskLog::getTriggerTime, todayStart)
                .in(SchedulerTaskLog::getStatus, 2, 3, 7);
        Long todayFail = logMapper.selectCount(todayFailWrapper);

        result.put("todayExecution", todayTotal);
        result.put("todaySuccess", todaySuccess);
        result.put("todayFail", todayFail);

        // 延时消息堆积数
        LambdaQueryWrapper<DelayMessage> pendingWrapper = new LambdaQueryWrapper<>();
        pendingWrapper.eq(DelayMessage::getStatus, 0);
        Long delayPending = delayMessageMapper.selectCount(pendingWrapper);
        result.put("delayPending", delayPending);

        // 在线执行器节点数
        LambdaQueryWrapper<ExecutorNode> onlineNodeWrapper = new LambdaQueryWrapper<>();
        onlineNodeWrapper.eq(ExecutorNode::getStatus, 1);
        Long onlineNodes = nodeMapper.selectCount(onlineNodeWrapper);
        Long totalNodes = nodeMapper.selectCount(null);
        result.put("onlineNodes", onlineNodes);
        result.put("totalNodes", totalNodes);

        return result;
    }

    @Override
    public Map<String, Object> getTaskExecutionTrend() {
        Map<String, Object> result = new HashMap<>();
        List<String> dates = new ArrayList<>();
        List<Long> totalList = new ArrayList<>();
        List<Long> successList = new ArrayList<>();
        List<Long> failList = new ArrayList<>();

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MM-dd");
        LocalDate today = LocalDate.now();

        for (int i = 6; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            LocalDateTime dayStart = date.atStartOfDay();
            LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();

            dates.add(date.format(fmt));

            LambdaQueryWrapper<SchedulerTaskLog> dayWrapper = new LambdaQueryWrapper<>();
            dayWrapper.ge(SchedulerTaskLog::getTriggerTime, dayStart)
                    .lt(SchedulerTaskLog::getTriggerTime, dayEnd);
            Long total = logMapper.selectCount(dayWrapper);
            totalList.add(total);

            LambdaQueryWrapper<SchedulerTaskLog> daySuccessWrapper = new LambdaQueryWrapper<>();
            daySuccessWrapper.ge(SchedulerTaskLog::getTriggerTime, dayStart)
                    .lt(SchedulerTaskLog::getTriggerTime, dayEnd)
                    .eq(SchedulerTaskLog::getStatus, 1);
            successList.add(logMapper.selectCount(daySuccessWrapper));

            LambdaQueryWrapper<SchedulerTaskLog> dayFailWrapper = new LambdaQueryWrapper<>();
            dayFailWrapper.ge(SchedulerTaskLog::getTriggerTime, dayStart)
                    .lt(SchedulerTaskLog::getTriggerTime, dayEnd)
                    .in(SchedulerTaskLog::getStatus, 2, 3, 7);
            failList.add(logMapper.selectCount(dayFailWrapper));
        }

        result.put("dates", dates);
        result.put("total", totalList);
        result.put("success", successList);
        result.put("fail", failList);

        return result;
    }

    @Override
    public Map<String, Object> getDelayMessageTrend() {
        Map<String, Object> result = new HashMap<>();
        List<String> hours = new ArrayList<>();
        List<Long> counts = new ArrayList<>();

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("HH:mm");
        LocalDateTime now = LocalDateTime.now().withMinute(0).withSecond(0).withNano(0);

        for (int i = 23; i >= 0; i--) {
            LocalDateTime hourStart = now.minusHours(i);
            LocalDateTime hourEnd = hourStart.plusHours(1);

            hours.add(hourStart.format(fmt));

            LambdaQueryWrapper<DelayMessage> wrapper = new LambdaQueryWrapper<>();
            wrapper.ge(DelayMessage::getActualTriggerTime, hourStart)
                    .lt(DelayMessage::getActualTriggerTime, hourEnd)
                    .isNotNull(DelayMessage::getActualTriggerTime);
            counts.add(delayMessageMapper.selectCount(wrapper));
        }

        result.put("hours", hours);
        result.put("counts", counts);

        return result;
    }

    @Override
    public Map<String, Object> getTaskSuccessRate() {
        Map<String, Object> result = new HashMap<>();

        LocalDateTime todayStart = LocalDate.now().atStartOfDay();

        LambdaQueryWrapper<SchedulerTaskLog> successWrapper = new LambdaQueryWrapper<>();
        successWrapper.ge(SchedulerTaskLog::getTriggerTime, todayStart)
                .eq(SchedulerTaskLog::getStatus, 1);
        Long success = logMapper.selectCount(successWrapper);

        LambdaQueryWrapper<SchedulerTaskLog> failWrapper = new LambdaQueryWrapper<>();
        failWrapper.ge(SchedulerTaskLog::getTriggerTime, todayStart)
                .in(SchedulerTaskLog::getStatus, 2, 3, 7);
        Long fail = logMapper.selectCount(failWrapper);

        LambdaQueryWrapper<SchedulerTaskLog> runningWrapper = new LambdaQueryWrapper<>();
        runningWrapper.ge(SchedulerTaskLog::getTriggerTime, todayStart)
                .eq(SchedulerTaskLog::getStatus, 0);
        Long running = logMapper.selectCount(runningWrapper);

        List<Map<String, Object>> data = new ArrayList<>();
        Map<String, Object> successItem = new HashMap<>();
        successItem.put("name", "成功");
        successItem.put("value", success);
        data.add(successItem);

        Map<String, Object> failItem = new HashMap<>();
        failItem.put("name", "失败");
        failItem.put("value", fail);
        data.add(failItem);

        Map<String, Object> runningItem = new HashMap<>();
        runningItem.put("name", "执行中");
        runningItem.put("value", running);
        data.add(runningItem);

        result.put("data", data);
        result.put("success", success);
        result.put("fail", fail);
        result.put("running", running);
        result.put("total", success + fail + running);

        return result;
    }

    @Override
    public Map<String, Object> getExecutorNodeDistribution() {
        Map<String, Object> result = new HashMap<>();

        LambdaQueryWrapper<ExecutorNode> onlineWrapper = new LambdaQueryWrapper<>();
        onlineWrapper.eq(ExecutorNode::getStatus, 1);
        Long online = nodeMapper.selectCount(onlineWrapper);

        LambdaQueryWrapper<ExecutorNode> offlineWrapper = new LambdaQueryWrapper<>();
        offlineWrapper.eq(ExecutorNode::getStatus, 0);
        Long offline = nodeMapper.selectCount(offlineWrapper);

        List<Map<String, Object>> data = new ArrayList<>();
        Map<String, Object> onlineItem = new HashMap<>();
        onlineItem.put("name", "在线");
        onlineItem.put("value", online);
        data.add(onlineItem);

        Map<String, Object> offlineItem = new HashMap<>();
        offlineItem.put("name", "离线");
        offlineItem.put("value", offline);
        data.add(offlineItem);

        result.put("data", data);
        result.put("online", online);
        result.put("offline", offline);
        result.put("total", online + offline);

        return result;
    }

    @Override
    public List<Map<String, Object>> getRecentLogs(int limit) {
        LambdaQueryWrapper<SchedulerTaskLog> wrapper = new LambdaQueryWrapper<>();
        wrapper.orderByDesc(SchedulerTaskLog::getTriggerTime);
        wrapper.last("LIMIT " + limit);
        List<SchedulerTaskLog> logs = logMapper.selectList(wrapper);

        List<Map<String, Object>> result = new ArrayList<>();
        for (SchedulerTaskLog logEntry : logs) {
            Map<String, Object> item = new HashMap<>();
            item.put("logId", logEntry.getLogId());
            item.put("taskId", logEntry.getTaskId());

            // 查询任务名称
            SchedulerTask task = taskMapper.selectById(logEntry.getTaskId());
            item.put("taskName", task != null ? task.getTaskName() : "未知任务");

            item.put("executorAddress", logEntry.getExecutorAddress());
            item.put("status", logEntry.getStatus());
            item.put("costMs", logEntry.getCostMs());
            item.put("triggerTime", logEntry.getTriggerTime() != null
                    ? logEntry.getTriggerTime().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                    : null);
            item.put("errorMsg", logEntry.getErrorMsg());
            result.add(item);
        }

        return result;
    }
}
