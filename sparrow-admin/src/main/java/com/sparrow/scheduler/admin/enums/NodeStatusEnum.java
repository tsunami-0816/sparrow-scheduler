package com.sparrow.scheduler.admin.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum NodeStatusEnum {

    OFFLINE(0, "离线"),
    ONLINE(1, "在线");

    private final Integer code;
    private final String desc;

    public static NodeStatusEnum getByCode(Integer code) {
        for (NodeStatusEnum status : values()) {
            if (status.getCode().equals(code)) {
                return status;
            }
        }
        return null;
    }
}
