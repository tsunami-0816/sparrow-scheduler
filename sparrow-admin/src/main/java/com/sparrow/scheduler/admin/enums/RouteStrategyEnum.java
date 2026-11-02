package com.sparrow.scheduler.admin.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 路由策略枚举
 * <p>
 * 支持以下路由策略：
 * <ul>
 *   <li>FIRST: 选择第一个可用节点</li>
 *   <li>ROUND_ROBIN: 轮询选择</li>
 *   <li>RANDOM: 随机选择</li>
 *   <li>CONSISTENT: 一致性HASH</li>
 *   <li>CONSISTENT_HASH: 一致性哈希（基于虚拟节点）</li>
 *   <li>FAILOVER: 故障转移 - 依次尝试节点</li>
 *   <li>LEAST_BUSY: 忙碌转移 - 选择排队最少的节点</li>
 *   <li>BROADCAST: 广播模式 - 所有节点都执行</li>
 *   <li>SHARDING: 分片模式 - 每个节点执行一个分片</li>
 * </ul>
 *
 * @author Sparrow Scheduler Team
 * @version 2.0.0
 */
@Getter
@AllArgsConstructor
public enum RouteStrategyEnum {

    FIRST("FIRST", "第一个"),
    ROUND_ROBIN("ROUND_ROBIN", "轮询"),
    RANDOM("RANDOM", "随机"),
    CONSISTENT("CONSISTENT", "一致性HASH"),
    CONSISTENT_HASH("CONSISTENT_HASH", "一致性哈希"),
    FAILOVER("FAILOVER", "故障转移"),
    LEAST_BUSY("LEAST_BUSY", "忙碌转移"),
    BROADCAST("BROADCAST", "广播"),
    SHARDING("SHARDING", "分片");

    private final String code;
    private final String desc;

    /**
     * 根据code获取枚举
     */
    public static RouteStrategyEnum getByCode(String code) {
        for (RouteStrategyEnum strategy : values()) {
            if (strategy.getCode().equals(code)) {
                return strategy;
            }
        }
        return null;
    }

    /**
     * 判断是否为广播模式
     */
    public boolean isBroadcast() {
        return this == BROADCAST;
    }

    /**
     * 判断是否为分片模式
     */
    public boolean isSharding() {
        return this == SHARDING;
    }

    /**
     * 判断是否为单节点模式
     */
    public boolean isSingleNode() {
        return this == FIRST || this == ROUND_ROBIN || this == RANDOM 
                || this == CONSISTENT || this == CONSISTENT_HASH
                || this == FAILOVER || this == LEAST_BUSY;
    }

    /**
     * 判断是否为哈希策略
     */
    public boolean isHashStrategy() {
        return this == CONSISTENT || this == CONSISTENT_HASH;
    }

    /**
     * 判断是否为故障转移策略
     */
    public boolean isFailoverStrategy() {
        return this == FAILOVER;
    }

    /**
     * 判断是否为忙碌转移策略
     */
    public boolean isLeastBusyStrategy() {
        return this == LEAST_BUSY;
    }
}