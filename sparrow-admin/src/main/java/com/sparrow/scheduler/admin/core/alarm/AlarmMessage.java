package com.sparrow.scheduler.admin.core.alarm;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 告警消息
 */
@Data
@Builder
public class AlarmMessage {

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
     * 目标名称（任务名/应用名）
     */
    private String targetName;

    /**
     * 异常信息
     */
    private String errorMsg;

    /**
     * 详情链接
     */
    private String detailUrl;

    /**
     * @成员列表（钉钉用）
     */
    private List<String> atMobiles;

    /**
     * 是否@所有人
     */
    private Boolean atAll;
}
