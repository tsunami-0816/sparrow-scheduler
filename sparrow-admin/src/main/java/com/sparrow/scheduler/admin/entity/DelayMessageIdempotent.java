package com.sparrow.scheduler.admin.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 延时消息幂等记录实体（同一 msgId 只允许成功触发一次）
 */
@Data
@TableName("delay_message_idempotent")
public class DelayMessageIdempotent {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 延时消息 ID
     */
    private Long msgId;

    /**
     * 执行节点标识（IP:hostname）
     */
    private String execNode;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;
}
