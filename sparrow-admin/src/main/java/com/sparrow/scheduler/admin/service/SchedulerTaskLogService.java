package com.sparrow.scheduler.admin.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.sparrow.scheduler.admin.entity.SchedulerTaskLog;
import java.time.LocalDateTime;

public interface SchedulerTaskLogService extends BaseService<SchedulerTaskLog> {

    IPage<SchedulerTaskLog> pageByTaskId(Long taskId, Integer current, Integer size);

    IPage<SchedulerTaskLog> pageByStatus(Integer status, Integer current, Integer size);

    IPage<SchedulerTaskLog> pageByTimeRange(LocalDateTime startTime, LocalDateTime endTime, Integer current, Integer size);

    long countByTaskId(Long taskId);

    long countByStatus(Integer status);

    /**
     * 异步保存任务日志（不阻塞调度线程）
     * <p>
     * 优化点：日志进入内存队列，由后台线程批量写入数据库
     *
     * @param taskLog 任务日志
     */
    void asyncSave(SchedulerTaskLog taskLog);
}
