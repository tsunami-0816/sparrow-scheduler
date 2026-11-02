package com.sparrow.scheduler.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sparrow.scheduler.admin.entity.DelayMessageIdempotent;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface DelayMessageIdempotentMapper extends BaseMapper<DelayMessageIdempotent> {
}
