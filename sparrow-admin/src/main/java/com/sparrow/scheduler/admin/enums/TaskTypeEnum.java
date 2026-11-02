package com.sparrow.scheduler.admin.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum TaskTypeEnum {

    CRON("CRON", "定时任务"),
    FIXED_RATE("FIXED_RATE", "固定频率任务"),
    DELAY("DELAY", "延时任务");

    private final String code;
    private final String desc;

    public static TaskTypeEnum getByCode(String code) {
        for (TaskTypeEnum type : values()) {
            if (type.getCode().equals(code)) {
                return type;
            }
        }
        return null;
    }
}
