package com.sparrow.scheduler.admin.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 告警配置实体
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("alarm_config")
public class AlarmConfig extends AdminBaseEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long configId;

    /**
     * 命名空间ID（多租户隔离）
     */
    private Long namespaceId;

    /**
     * 配置名称
     */
    private String configName;

    /**
     * 告警渠道：DINGTALK/EMAIL
     */
    private String channel;

    /**
     * 告警场景：TASK_FAILURE/TASK_TIMEOUT/EXECUTOR_OFFLINE/DEAD_MESSAGE
     */
    private String scenario;

    /**
     * 关联类型：TASK/EXECUTOR_APP/GLOBAL
     */
    private String targetType;

    /**
     * 关联ID（任务ID/应用ID，GLOBAL时为0）
     */
    private Long targetId;

    /**
     * 钉钉Webhook URL
     */
    private String webhookUrl;

    /**
     * 钉钉加签密钥（可选）
     */
    private String secret;

    /**
     * 钉钉@成员手机号，逗号分隔
     */
    private String atMobiles;

    /**
     * 邮件收件人，多个用逗号分隔
     */
    private String emailTo;

    /**
     * 邮件抄送，多个用逗号分隔
     */
    private String emailCc;

    /**
     * 邮件主题前缀
     */
    private String emailSubject;

    /**
     * 静默期（秒），同一规则在此时间内只发一次
     */
    private Integer silencePeriod;

    /**
     * 是否启用
     */
    private Integer enabled;
}
