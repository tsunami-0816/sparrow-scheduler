package com.sparrow.scheduler.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sparrow.scheduler.admin.core.log.AsyncLogWriter;
import com.sparrow.scheduler.admin.entity.SchedulerTaskLog;
import com.sparrow.scheduler.admin.mapper.SchedulerTaskLogMapper;
import com.sparrow.scheduler.admin.service.SchedulerTaskLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class SchedulerTaskLogServiceImpl extends BaseServiceImpl<SchedulerTaskLogMapper, SchedulerTaskLog> implements SchedulerTaskLogService {

    private final AsyncLogWriter asyncLogWriter;

    @Override
    public IPage<SchedulerTaskLog> pageByTaskId(Long taskId, Integer current, Integer size) {
        Page<SchedulerTaskLog> page = new Page<>(current, size);
        LambdaQueryWrapper<SchedulerTaskLog> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SchedulerTaskLog::getTaskId, taskId);
        wrapper.orderByDesc(SchedulerTaskLog::getTriggerTime);
        return baseMapper.selectPage(page, wrapper);
    }

    @Override
    public IPage<SchedulerTaskLog> pageByStatus(Integer status, Integer current, Integer size) {
        Page<SchedulerTaskLog> page = new Page<>(current, size);
        LambdaQueryWrapper<SchedulerTaskLog> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SchedulerTaskLog::getStatus, status);
        wrapper.orderByDesc(SchedulerTaskLog::getTriggerTime);
        return baseMapper.selectPage(page, wrapper);
    }

    @Override
    public IPage<SchedulerTaskLog> pageByTimeRange(LocalDateTime startTime, LocalDateTime endTime, Integer current, Integer size) {
        Page<SchedulerTaskLog> page = new Page<>(current, size);
        LambdaQueryWrapper<SchedulerTaskLog> wrapper = new LambdaQueryWrapper<>();
        if (startTime != null) {
            wrapper.ge(SchedulerTaskLog::getTriggerTime, startTime);
        }
        if (endTime != null) {
            wrapper.le(SchedulerTaskLog::getTriggerTime, endTime);
        }
        wrapper.orderByDesc(SchedulerTaskLog::getTriggerTime);
        return baseMapper.selectPage(page, wrapper);
    }

    @Override
    public long countByTaskId(Long taskId) {
        LambdaQueryWrapper<SchedulerTaskLog> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SchedulerTaskLog::getTaskId, taskId);
        return baseMapper.selectCount(wrapper);
    }

    @Override
    public long countByStatus(Integer status) {
        LambdaQueryWrapper<SchedulerTaskLog> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SchedulerTaskLog::getStatus, status);
        return baseMapper.selectCount(wrapper);
    }

    /**
     * 异步保存任务日志
     * 优化点：通过 AsyncLogWriter 进入内存队列，批量异步写入数据库
     */
    @Override
    public void asyncSave(SchedulerTaskLog taskLog) {
        asyncLogWriter.asyncSave(taskLog);
    }

    @Override
    protected void buildQueryWrapper(LambdaQueryWrapper<SchedulerTaskLog> wrapper, SchedulerTaskLog queryWrapper) {
        if (queryWrapper.getTaskId() != null) {
            wrapper.eq(SchedulerTaskLog::getTaskId, queryWrapper.getTaskId());
        }
        if (queryWrapper.getStatus() != null) {
            wrapper.eq(SchedulerTaskLog::getStatus, queryWrapper.getStatus());
        }
        if (queryWrapper.getExecutorAddress() != null && !queryWrapper.getExecutorAddress().isEmpty()) {
            wrapper.like(SchedulerTaskLog::getExecutorAddress, queryWrapper.getExecutorAddress());
        }
        wrapper.orderByDesc(SchedulerTaskLog::getTriggerTime);
    }
}
