package com.sparrow.scheduler.admin.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sparrow.scheduler.admin.core.scheduler.TaskSchedulerEngine;
import com.sparrow.scheduler.admin.dto.SchedulerTaskLogQueryDTO;
import com.sparrow.scheduler.admin.dto.SchedulerTaskQueryDTO;
import com.sparrow.scheduler.admin.entity.SchedulerTask;
import com.sparrow.scheduler.admin.entity.SchedulerTaskLog;
import com.sparrow.scheduler.admin.service.SchedulerTaskLogService;
import com.sparrow.scheduler.admin.service.SchedulerTaskService;
import com.sparrow.scheduler.common.result.Result;
import com.sparrow.scheduler.common.util.CronUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 调度任务管理控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
@Tag(name = "任务管理", description = "任务的增删改查、启停、手动执行")
public class SchedulerTaskController {

    private final SchedulerTaskService taskService;
    private final TaskSchedulerEngine schedulerEngine;
    private final SchedulerTaskLogService taskLogService;

    @GetMapping("/page")
    @Operation(summary = "分页查询任务列表")
    public Result<IPage<SchedulerTask>> page(SchedulerTaskQueryDTO queryDTO) {
        SchedulerTask query = new SchedulerTask();
        query.setTaskName(queryDTO.getTaskName());
        query.setTaskType(queryDTO.getTaskType());
        query.setStatus(queryDTO.getStatus());
        query.setExecutorAppId(queryDTO.getExecutorAppId());
        IPage<SchedulerTask> page = taskService.page(
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(
                        queryDTO.getCurrent(), queryDTO.getSize()),
                query);
        return Result.success(page);
    }

    @GetMapping("/{taskId}")
    @Operation(summary = "获取任务详情")
    public Result<SchedulerTask> getById(@PathVariable Long taskId) {
        return Result.success(taskService.getByTaskId(taskId));
    }

    @PostMapping
    @Operation(summary = "创建任务")
    public Result<Long> create(@RequestBody SchedulerTask task) {
        // 生成全链路追踪ID（若调用方未传入），入库时持久化
        if (task.getTraceId() == null || task.getTraceId().isBlank()) {
            task.setTraceId(java.util.UUID.randomUUID().toString().replace("-", ""));
        }
        taskService.save(task);
        // 如果任务状态为运行中，注册到调度引擎
        if (task.getStatus() != null && task.getStatus() == 1) {
            schedulerEngine.registerTask(task);
        }
        log.info("创建任务: taskId={}, taskName={}, traceId={}",
                task.getTaskId(), task.getTaskName(), task.getTraceId());
        return Result.success(task.getTaskId());
    }

    @PutMapping("/{taskId}")
    @Operation(summary = "更新任务")
    public Result<Void> update(@PathVariable Long taskId, @RequestBody SchedulerTask task) {
        task.setTaskId(taskId);
        taskService.updateById(task);
        // 失效缓存，避免后续 startTask 读到旧的任务配置（如旧的路由策略）
        schedulerEngine.removeTaskFromScheduler(taskId);
        // 如果任务正在运行，重新注册到调度引擎
        SchedulerTask updated = taskService.getByTaskId(taskId);
        if (updated.getStatus() != null && updated.getStatus() == 1) {
            schedulerEngine.registerTask(updated);
        }
        return Result.success();
    }

    @DeleteMapping("/{taskId}")
    @Operation(summary = "删除任务")
    public Result<Void> delete(@PathVariable Long taskId) {
        schedulerEngine.removeTaskFromScheduler(taskId);
        taskService.removeById(taskId);
        log.info("删除任务: taskId={}", taskId);
        return Result.success();
    }

    @PostMapping("/{taskId}/start")
    @Operation(summary = "启动任务")
    public Result<Void> start(@PathVariable Long taskId) {
        schedulerEngine.startTask(taskId);
        return Result.success();
    }

    @PostMapping("/{taskId}/stop")
    @Operation(summary = "停止任务")
    public Result<Void> stop(@PathVariable Long taskId) {
        schedulerEngine.stopTask(taskId);
        return Result.success();
    }

    @PostMapping("/{taskId}/execute")
    @Operation(summary = "手动执行一次")
    public Result<Void> execute(@PathVariable Long taskId) {
        // 立即执行一次并写入日志（不影响已注册的定时调度）
        // 必须从 DB 读取最新任务配置，确保编辑后的路由策略立即生效
        schedulerEngine.triggerOnceImmediately(taskId);
        log.info("手动触发任务: taskId={}", taskId);
        return Result.success();
    }

    @PostMapping("/cron/validate")
    @Operation(summary = "校验Cron表达式")
    public Result<Map<String, Object>> validateCron(@RequestBody Map<String, String> body) {
        String cron = body.get("cronExpression");
        Map<String, Object> result = new HashMap<>();
        result.put("valid", CronUtil.isValid(cron));
        return Result.success(result);
    }

    @PostMapping("/cron/next")
    @Operation(summary = "获取Cron下次执行时间")
    public Result<Map<String, Object>> nextCron(@RequestBody Map<String, String> body) {
        String cron = body.get("cronExpression");
        Date nextTime = CronUtil.getNextTime(cron);
        Map<String, Object> result = new HashMap<>();
        result.put("nextTime", nextTime);
        return Result.success(result);
    }

    // ==================== 执行日志 ====================

    @GetMapping("/logs/page")
    @Operation(summary = "分页查询执行日志")
    public Result<IPage<SchedulerTaskLog>> logPage(SchedulerTaskLogQueryDTO queryDTO) {
        LambdaQueryWrapper<SchedulerTaskLog> wrapper = new LambdaQueryWrapper<>();
        if (queryDTO.getTaskId() != null) {
            wrapper.eq(SchedulerTaskLog::getTaskId, queryDTO.getTaskId());
        }
        if (queryDTO.getStatus() != null) {
            wrapper.eq(SchedulerTaskLog::getStatus, queryDTO.getStatus());
        }
        if (queryDTO.getExecutorAddress() != null && !queryDTO.getExecutorAddress().isEmpty()) {
            wrapper.like(SchedulerTaskLog::getExecutorAddress, queryDTO.getExecutorAddress());
        }
        if (queryDTO.getStartTime() != null) {
            wrapper.ge(SchedulerTaskLog::getTriggerTime, queryDTO.getStartTime());
        }
        if (queryDTO.getEndTime() != null) {
            wrapper.le(SchedulerTaskLog::getTriggerTime, queryDTO.getEndTime());
        }
        wrapper.orderByDesc(SchedulerTaskLog::getTriggerTime);
        IPage<SchedulerTaskLog> page = taskLogService.page(
                new Page<>(queryDTO.getCurrent(), queryDTO.getSize()), wrapper);
        return Result.success(page);
    }

    @GetMapping("/logs/{logId}")
    @Operation(summary = "获取执行日志详情")
    public Result<SchedulerTaskLog> getLogById(@PathVariable Long logId) {
        return Result.success(taskLogService.getById(logId));
    }

    @PostMapping("/logs/{logId}/rerun")
    @Operation(summary = "重跑失败任务")
    public Result<Void> rerunLog(@PathVariable Long logId) {
        SchedulerTaskLog taskLog = taskLogService.getById(logId);
        if (taskLog == null) {
            return Result.error(404, "日志不存在");
        }
        // 重跑必须真正触发一次执行并写入新的执行日志，而不是仅重新注册调度
        schedulerEngine.triggerOnceImmediately(taskLog.getTaskId());
        log.info("重跑任务: logId={}, taskId={}", logId, taskLog.getTaskId());
        return Result.success();
    }

    @PostMapping("/logs/rerun/batch")
    @Operation(summary = "批量重跑失败任务")
    public Result<Integer> batchRerunLogs(@RequestBody Map<String, List<Long>> body) {
        List<Long> logIds = body.get("logIds");
        if (logIds == null || logIds.isEmpty()) {
            return Result.success(0);
        }
        int count = 0;
        for (Long logId : logIds) {
            SchedulerTaskLog taskLog = taskLogService.getById(logId);
            if (taskLog == null) {
                continue;
            }
            try {
                // 逐条真正触发执行，并各自生成新的执行日志
                schedulerEngine.triggerOnceImmediately(taskLog.getTaskId());
                count++;
            } catch (Exception e) {
                log.warn("批量重跑单条失败: logId={}, taskId={}", logId, taskLog.getTaskId(), e);
            }
        }
        log.info("批量重跑任务: logIds={}, 成功数={}", logIds, count);
        return Result.success(count);
    }
}
