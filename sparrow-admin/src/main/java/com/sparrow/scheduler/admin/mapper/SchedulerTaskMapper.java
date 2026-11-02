package com.sparrow.scheduler.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sparrow.scheduler.admin.entity.SchedulerTask;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface SchedulerTaskMapper extends BaseMapper<SchedulerTask> {
}
