package com.sparrow.scheduler.admin.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum LogStatusEnum {

    EXECUTING(0, "执行中"),
    SUCCESS(1, "成功"),
    FAILED(2, "失败"),
    TIMEOUT(3, "超时"),
    RETRYING(4, "重试中"),
    SKIPPED(5, "跳过"),
    DISCARDED(6, "丢弃"),
    MAX_RETRY_FAILED(7, "重试耗尽");

    private final Integer code;
    private final String desc;

    public static LogStatusEnum getByCode(Integer code) {
        for (LogStatusEnum status : values()) {
            if (status.getCode().equals(code)) {
                return status;
            }
        }
        return null;
    }
}
