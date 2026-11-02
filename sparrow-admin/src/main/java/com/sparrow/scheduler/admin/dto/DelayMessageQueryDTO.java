package com.sparrow.scheduler.admin.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 延时消息查询DTO
 */
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public class DelayMessageQueryDTO extends PageQuery implements Serializable {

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
     * 消息状态
     */
    private Integer status;

    /**
     * 开始时间（用于筛选创建时间）
     */
    private LocalDateTime startTime;

    /**
     * 结束时间（用于筛选创建时间）
     */
    private LocalDateTime endTime;
}
