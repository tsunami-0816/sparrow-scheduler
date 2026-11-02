package com.sparrow.scheduler.admin.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 告警渠道枚举
 */
@Getter
@AllArgsConstructor
public enum AlarmChannelEnum {

    DINGTALK("DINGTALK", "钉钉机器人"),
    EMAIL("EMAIL", "邮件");

    private final String code;
    private final String desc;

    public static AlarmChannelEnum getByCode(String code) {
        for (AlarmChannelEnum channel : values()) {
            if (channel.getCode().equals(code)) {
                return channel;
            }
        }
        return null;
    }
}
