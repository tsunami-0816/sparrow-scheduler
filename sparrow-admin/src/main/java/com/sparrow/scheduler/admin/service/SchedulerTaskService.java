package com.sparrow.scheduler.admin.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.sparrow.scheduler.admin.entity.SchedulerTask;

public interface SchedulerTaskService extends BaseService<SchedulerTask> {

    SchedulerTask getByTaskId(Long taskId);

    IPage<SchedulerTask> pageByTaskType(String taskType, Integer current, Integer size);

    IPage<SchedulerTask> pageByStatus(Integer status, Integer current, Integer size);

    boolean startTask(Long taskId);

    boolean stopTask(Long taskId);
}
