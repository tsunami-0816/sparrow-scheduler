package com.sparrow.scheduler.admin.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.sparrow.scheduler.admin.dto.DeadMessageQueryDTO;
import com.sparrow.scheduler.admin.entity.DelayMessageDead;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 死信消息服务接口
 */
public interface DelayMessageDeadService extends BaseService<DelayMessageDead> {

    /**
     * 根据Topic分页查询
     *
     * @param topic  消息Topic
     * @param current 当前页
     * @param size   每页大小
     * @return 分页结果
     */
    IPage<DelayMessageDead> pageByTopic(String topic, Integer current, Integer size);

    /**
     * 根据时间范围查询
     *
     * @param startTime 开始时间
     * @param endTime   结束时间
     * @return 死信消息列表
     */
    List<DelayMessageDead> getByDeadTimeRange(LocalDateTime startTime, LocalDateTime endTime);

    /**
     * 统计指定Topic的死信数量
     *
     * @param topic 消息Topic
     * @return 死信数量
     */
    long countByTopic(String topic);

    /**
     * 分页查询死信消息（支持多条件筛选）
     *
     * @param queryDTO 查询条件
     * @return 分页结果
     */
    IPage<DelayMessageDead> pageDeadMessages(DeadMessageQueryDTO queryDTO);

    /**
     * 根据消息ID查询死信
     *
     * @param msgId 消息ID
     * @return 死信消息详情
     */
    DelayMessageDead getDeadMessageByMsgId(Long msgId);
}
