package com.sparrow.scheduler.admin.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum DelayMessageStatusEnum {

    PENDING(0, "待触发"),
    PROCESSING(1, "处理中"),
    SUCCESS(2, "成功"),
    FAILED(3, "失败"),
    DEAD(4, "死信");

    private final Integer code;
    private final String desc;

    public static DelayMessageStatusEnum getByCode(Integer code) {
        for (DelayMessageStatusEnum status : values()) {
            if (status.getCode().equals(code)) {
                return status;
            }
        }
        return null;
    }
}
