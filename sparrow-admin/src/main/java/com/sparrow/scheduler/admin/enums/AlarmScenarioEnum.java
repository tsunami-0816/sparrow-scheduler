package com.sparrow.scheduler.admin.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 告警场景枚举
 */
@Getter
@AllArgsConstructor
public enum AlarmScenarioEnum {

    TASK_FAILURE("TASK_FAILURE", "任务失败"),
    TASK_TIMEOUT("TASK_TIMEOUT", "任务超时"),
    EXECUTOR_OFFLINE("EXECUTOR_OFFLINE", "执行器离线"),
    MAX_RETRY_EXHAUSTED("MAX_RETRY_EXHAUSTED", "重试耗尽"),
    DEAD_MESSAGE("DEAD_MESSAGE", "消息死信"),
    EXECUTOR_UNAVAILABLE("EXECUTOR_UNAVAILABLE", "执行器不可用");

    private final String code;
    private final String desc;

    public static AlarmScenarioEnum getByCode(String code) {
        for (AlarmScenarioEnum scenario : values()) {
            if (scenario.getCode().equals(code)) {
                return scenario;
            }
        }
        return null;
    }
}
