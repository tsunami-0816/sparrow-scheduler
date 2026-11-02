package com.sparrow.scheduler.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sparrow.scheduler.admin.dto.DeadMessageQueryDTO;
import com.sparrow.scheduler.admin.entity.DelayMessageDead;
import com.sparrow.scheduler.admin.enums.DelayMessageStatusEnum;
import com.sparrow.scheduler.admin.mapper.DelayMessageDeadMapper;
import com.sparrow.scheduler.admin.service.DelayMessageDeadService;
import com.sparrow.scheduler.common.enums.ErrorCodeEnum;
import com.sparrow.scheduler.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 死信消息服务实现类
 */
@Slf4j
@Service
public class DelayMessageDeadServiceImpl extends BaseServiceImpl<DelayMessageDeadMapper, DelayMessageDead>
        implements DelayMessageDeadService {

    @Override
    public IPage<DelayMessageDead> pageByTopic(String topic, Integer current, Integer size) {
        Page<DelayMessageDead> page = new Page<>(current, size);
        LambdaQueryWrapper<DelayMessageDead> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(DelayMessageDead::getTopic, topic);
        wrapper.orderByDesc(DelayMessageDead::getDeadTime);
        return baseMapper.selectPage(page, wrapper);
    }

    @Override
    public List<DelayMessageDead> getByDeadTimeRange(LocalDateTime startTime, LocalDateTime endTime) {
        LambdaQueryWrapper<DelayMessageDead> wrapper = new LambdaQueryWrapper<>();
        if (startTime != null) {
            wrapper.ge(DelayMessageDead::getDeadTime, startTime);
        }
        if (endTime != null) {
            wrapper.le(DelayMessageDead::getDeadTime, endTime);
        }
        wrapper.orderByDesc(DelayMessageDead::getDeadTime);
        return baseMapper.selectList(wrapper);
    }

    @Override
    public long countByTopic(String topic) {
        LambdaQueryWrapper<DelayMessageDead> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(DelayMessageDead::getTopic, topic);
        return baseMapper.selectCount(wrapper);
    }

    @Override
    public IPage<DelayMessageDead> pageDeadMessages(DeadMessageQueryDTO queryDTO) {
        Page<DelayMessageDead> page = new Page<>(queryDTO.getCurrent(), queryDTO.getSize());
        LambdaQueryWrapper<DelayMessageDead> wrapper = new LambdaQueryWrapper<>();

        if (queryDTO.getTopic() != null && !queryDTO.getTopic().isEmpty()) {
            wrapper.eq(DelayMessageDead::getTopic, queryDTO.getTopic());
        }

        if (queryDTO.getBizId() != null && !queryDTO.getBizId().isEmpty()) {
            wrapper.eq(DelayMessageDead::getBizId, queryDTO.getBizId());
        }

        if (queryDTO.getStatus() != null) {
            wrapper.eq(DelayMessageDead::getStatus, queryDTO.getStatus());
        }

        if (queryDTO.getDeadReason() != null && !queryDTO.getDeadReason().isEmpty()) {
            wrapper.like(DelayMessageDead::getDeadReason, queryDTO.getDeadReason());
        }

        if (queryDTO.getStartTime() != null) {
            wrapper.ge(DelayMessageDead::getDeadTime, queryDTO.getStartTime());
        }

        if (queryDTO.getEndTime() != null) {
            wrapper.le(DelayMessageDead::getDeadTime, queryDTO.getEndTime());
        }

        wrapper.orderByDesc(DelayMessageDead::getDeadTime);

        return baseMapper.selectPage(page, wrapper);
    }

    @Override
    public DelayMessageDead getDeadMessageByMsgId(Long msgId) {
        DelayMessageDead deadMessage = super.getById(msgId);
        if (deadMessage == null) {
            throw new BusinessException(ErrorCodeEnum.MESSAGE_DEAD_NOT_FOUND);
        }
        return deadMessage;
    }

    @Override
    protected void buildQueryWrapper(LambdaQueryWrapper<DelayMessageDead> wrapper, DelayMessageDead queryWrapper) {
        if (queryWrapper.getTopic() != null && !queryWrapper.getTopic().isEmpty()) {
            wrapper.eq(DelayMessageDead::getTopic, queryWrapper.getTopic());
        }
        if (queryWrapper.getDeadReason() != null && !queryWrapper.getDeadReason().isEmpty()) {
            wrapper.like(DelayMessageDead::getDeadReason, queryWrapper.getDeadReason());
        }
        wrapper.orderByDesc(DelayMessageDead::getDeadTime);
    }
}
