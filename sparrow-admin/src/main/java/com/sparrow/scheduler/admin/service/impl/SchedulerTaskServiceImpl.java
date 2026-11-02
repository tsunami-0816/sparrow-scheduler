package com.sparrow.scheduler.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sparrow.scheduler.admin.entity.SchedulerTask;
import com.sparrow.scheduler.admin.enums.TaskStatusEnum;
import com.sparrow.scheduler.admin.mapper.SchedulerTaskMapper;
import com.sparrow.scheduler.admin.service.SchedulerTaskService;
import com.sparrow.scheduler.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class SchedulerTaskServiceImpl extends BaseServiceImpl<SchedulerTaskMapper, SchedulerTask> implements SchedulerTaskService {

    @Override
    public SchedulerTask getByTaskId(Long taskId) {
        SchedulerTask task = baseMapper.selectById(taskId);
        if (task == null) {
            throw new BusinessException("任务不存在");
        }
        return task;
    }

    @Override
    public IPage<SchedulerTask> pageByTaskType(String taskType, Integer current, Integer size) {
        Page<SchedulerTask> page = new Page<>(current, size);
        LambdaQueryWrapper<SchedulerTask> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SchedulerTask::getTaskType, taskType);
        wrapper.orderByDesc(SchedulerTask::getCreateTime);
        return baseMapper.selectPage(page, wrapper);
    }

    @Override
    public IPage<SchedulerTask> pageByStatus(Integer status, Integer current, Integer size) {
        Page<SchedulerTask> page = new Page<>(current, size);
        LambdaQueryWrapper<SchedulerTask> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SchedulerTask::getStatus, status);
        wrapper.orderByDesc(SchedulerTask::getCreateTime);
        return baseMapper.selectPage(page, wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean startTask(Long taskId) {
        SchedulerTask task = getByTaskId(taskId);
        if (TaskStatusEnum.RUNNING.getCode().equals(task.getStatus())) {
            throw new BusinessException("任务已在运行中");
        }
        task.setStatus(TaskStatusEnum.RUNNING.getCode());
        int rows = baseMapper.updateById(task);
        log.info("启动任务: {}", taskId);
        return rows > 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean stopTask(Long taskId) {
        SchedulerTask task = getByTaskId(taskId);
        if (TaskStatusEnum.STOPPED.getCode().equals(task.getStatus())) {
            throw new BusinessException("任务已停止");
        }
        task.setStatus(TaskStatusEnum.STOPPED.getCode());
        int rows = baseMapper.updateById(task);
        log.info("停止任务: {}", taskId);
        return rows > 0;
    }

    @Override
    protected void buildQueryWrapper(LambdaQueryWrapper<SchedulerTask> wrapper, SchedulerTask queryWrapper) {
        if (queryWrapper.getTaskName() != null && !queryWrapper.getTaskName().isEmpty()) {
            wrapper.like(SchedulerTask::getTaskName, queryWrapper.getTaskName());
        }
        if (queryWrapper.getTaskType() != null && !queryWrapper.getTaskType().isEmpty()) {
            wrapper.eq(SchedulerTask::getTaskType, queryWrapper.getTaskType());
        }
        if (queryWrapper.getStatus() != null) {
            wrapper.eq(SchedulerTask::getStatus, queryWrapper.getStatus());
        }
        if (queryWrapper.getExecutorAppId() != null) {
            wrapper.eq(SchedulerTask::getExecutorAppId, queryWrapper.getExecutorAppId());
        }
        wrapper.orderByDesc(SchedulerTask::getCreateTime);
    }
}
