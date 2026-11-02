package com.sparrow.scheduler.admin.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("scheduler_task")
public class SchedulerTask extends AdminBaseEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long taskId;

    /**
     * 全链路追踪ID（每次调度入口生成，贯穿整个日志链路）
     */
    private String traceId;

    /**
     * 命名空间ID（多租户隔离）
     */
    private Long namespaceId;

    private String taskName;

    /**
     * 执行器任务标识（对应执行器侧 @SparrowJob(name=...) 的 name）
     * 调度中心调用执行器时，将该值作为 jobName 传给执行器，执行器据此从 JobRegistry 查找对应处理方法。
     * 区别于 taskName（仅用于展示），executorHandler 是执行器侧的真实任务唯一标识。
     */
    private String executorHandler;

    private String taskType;

    private String cronExpression;

    private Long executorAppId;

    private String routeStrategy;

    /**
     * 执行模式：SINGLE-单节点, BROADCAST-广播, SHARDING-分片
     */
    private String executeMode;

    /**
     * 分片数量（分片模式使用，0表示自动根据节点数分配）
     */
    private Integer shardCount;

    /**
     * 是否按节点权重分配分片
     */
    private Boolean weightSharding;

    private String blockStrategy;

    /**
     * 重试次数（0表示不重试）
     */
    private Integer retryCount;

    /**
     * 重试间隔（秒）
     */
    private Integer retryInterval;

    /**
     * 是否启用指数退避
     */
    private Boolean retryExponentialBackoff;

    /**
     * 是否仅系统异常重试（true: 仅系统异常重试, false: 所有异常都重试）
     */
    private Boolean retrySystemErrorOnly;

    /**
     * 超时是否重试
     */
    private Boolean retryOnTimeout;

    /**
     * 执行超时时间（秒）
     */
    private Integer timeoutSeconds;

    private Integer status;

    private String remark;

    /**
     * 任务参数（JSON格式，传递给执行器）
     */
    private String taskParam;
}
