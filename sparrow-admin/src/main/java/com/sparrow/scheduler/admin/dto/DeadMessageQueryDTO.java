package com.sparrow.scheduler.admin.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 死信消息查询DTO
 */
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public class DeadMessageQueryDTO extends PageQuery implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 消息Topic
     */
    private String topic;

    /**
     * 业务ID
     */
    private String bizId;

    /**
     * 状态（0=失败，5=已重发）
     */
    private Integer status;

    /**
     * 死信原因（模糊查询）
     */
    private String deadReason;

    /**
     * 开始时间（死信产生时间）
     */
    private LocalDateTime startTime;

    /**
     * 结束时间（死信产生时间）
     */
    private LocalDateTime endTime;
}
