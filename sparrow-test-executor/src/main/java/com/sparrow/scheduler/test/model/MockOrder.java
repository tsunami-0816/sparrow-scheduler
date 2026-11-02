package com.sparrow.scheduler.test.model;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 模拟订单实体
 */
@Data
public class MockOrder implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 订单ID */
    private String orderId;

    /** 用户ID */
    private String userId;

    /** 金额 */
    private BigDecimal amount;

    /**
     * 订单状态
     * 0-待支付 1-已支付 2-已取消 3-超时取消
     */
    private Integer status;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 预期超时时间 */
    private LocalDateTime expectTimeoutTime;

    /** 实际触发时间 */
    private LocalDateTime actualTimeoutTime;

    /** 取消原因 */
    private String cancelReason;

    /** 触发误差（毫秒） */
    private Long triggerDelayMs;

    /** 回调重试次数 */
    private int callbackRetryCount;

    /** 延时消息ID */
    private Long msgId;
}
