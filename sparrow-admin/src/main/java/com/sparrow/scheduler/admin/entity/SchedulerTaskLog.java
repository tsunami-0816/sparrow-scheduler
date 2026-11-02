package com.sparrow.scheduler.admin.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("scheduler_task_log")
public class SchedulerTaskLog extends AdminBaseEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long logId;

    /**
     * 命名空间ID（多租户隔离）
     */
    private Long namespaceId;

    private Long taskId;

    private String executorAddress;

    private LocalDateTime triggerTime;

    private LocalDateTime finishTime;

    private Long costMs;

    private Integer status;

    private String result;

    private String errorMsg;

    /**
     * 异常堆栈
     */
    private String exceptionStack;

    private Integer shardIndex;

    private Integer shardTotal;

    /**
     * 重试次数（0表示首次执行，>0表示重试）
     */
    private Integer retryCount;

    /**
     * 是否重试日志
     */
    private Boolean isRetry;
}
