package com.sparrow.scheduler.admin.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("delay_message_dead")
public class DelayMessageDead extends AdminBaseEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long msgId;

    /**
     * 全链路追踪ID（从 delay_message 同步过来）
     */
    private String traceId;

    /**
     * 命名空间ID（多租户隔离，与 delay_message 同步）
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

    private String deadReason;

    private LocalDateTime deadTime;
}
