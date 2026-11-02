package com.sparrow.scheduler.admin.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 阻塞处理策略枚举
 * <p>
 * 当任务上次执行未完成，新的触发到来时的处理策略：
 * <ul>
 *   <li>SERIAL: 单机串行 - 上次未完成则本次跳过，等待下次触发</li>
 *   <li>DISCARD: 丢弃后续 - 上次未完成则本次直接丢弃</li>
 *   <li>COVERAGE: 覆盖之前 - 中断上次执行，立即执行本次</li>
 *   <li>PARALLEL: 并行执行 - 上次未完成也执行本次（互不影响）</li>
 * </ul>
 */
@Getter
@AllArgsConstructor
public enum BlockStrategyEnum {

    SERIAL("SERIAL", "单机串行"),
    DISCARD("DISCARD", "丢弃后续"),
    COVERAGE("COVERAGE", "覆盖之前"),
    PARALLEL("PARALLEL", "并行执行");

    private final String code;
    private final String desc;

    public static BlockStrategyEnum getByCode(String code) {
        for (BlockStrategyEnum strategy : values()) {
            if (strategy.getCode().equals(code)) {
                return strategy;
            }
        }
        return SERIAL;
    }
}
