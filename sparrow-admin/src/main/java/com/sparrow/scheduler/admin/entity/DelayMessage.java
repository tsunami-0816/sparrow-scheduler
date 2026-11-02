package com.sparrow.scheduler.admin.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("delay_message")
public class DelayMessage extends AdminBaseEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long msgId;

    /**
     * 全链路追踪ID（投递时生成，贯穿回调、重试、死信转移链路）
     */
    private String traceId;

    /**
     * 命名空间ID（多租户隔离）
     */
    private Long namespaceId;

    private String topic;

    private String bizId;

    private String body;

    private Long delayMs;

    private LocalDateTime expectTriggerTime;

    private LocalDateTime actualTriggerTime;

    private Integer status;

    private Integer retryCount;

    private Integer maxRetry;

    private String callbackUrl;
}
