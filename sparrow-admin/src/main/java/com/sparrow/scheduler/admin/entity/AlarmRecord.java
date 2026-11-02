package com.sparrow.scheduler.admin.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 告警记录实体
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("alarm_record")
public class AlarmRecord extends AdminBaseEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long recordId;

    /**
     * 命名空间ID（多租户隔离）
     */
    private Long namespaceId;

    /**
     * 告警配置ID
     */
    private Long configId;

    /**
     * 告警渠道
     */
    private String channel;

    /**
     * 告警场景
     */
    private String scenario;

    /**
     * 关联类型
     */
    private String targetType;

    /**
     * 关联ID
     */
    private Long targetId;

    /**
     * 告警标题
     */
    private String title;

    /**
     * 告警内容
     */
    private String content;

    /**
     * 告警级别：INFO/WARN/ERROR
     */
    private String level;

    /**
     * 发送状态
     */
    private Integer status;

    /**
     * 错误信息
     */
    private String errorMsg;

    /**
     * 恢复通知ID（恢复时使用）
     */
    private Long recoverRecordId;
}
