package com.sparrow.scheduler.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sparrow.scheduler.admin.entity.IdempotentRecord;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface IdempotentRecordMapper extends BaseMapper<IdempotentRecord> {
}
