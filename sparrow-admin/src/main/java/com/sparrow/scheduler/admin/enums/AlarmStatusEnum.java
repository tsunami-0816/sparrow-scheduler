package com.sparrow.scheduler.admin.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 告警状态枚举
 */
@Getter
@AllArgsConstructor
public enum AlarmStatusEnum {

    PENDING(0, "待发送"),
    SENT(1, "已发送"),
    FAILED(2, "发送失败"),
    SUPPRESSED(3, "已抑制"),
    RECOVERED(4, "已恢复");

    private final Integer code;
    private final String desc;

    public static AlarmStatusEnum getByCode(Integer code) {
        if (code == null) return null;
        for (AlarmStatusEnum status : values()) {
            if (status.getCode().equals(code)) {
                return status;
            }
        }
        return null;
    }
}
