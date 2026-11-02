package com.sparrow.scheduler.test.service;

import com.sparrow.scheduler.test.model.MockOrder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 模拟订单服务
 * <p>
 * 提供订单创建、取消、库存回滚等模拟功能。
 * 使用内存存储，验证延时消息触发后的业务处理。
 */
@Slf4j
@Service
public class MockOrderService {

    private final Map<String, MockOrder> orders = new ConcurrentHashMap<>();
    private final AtomicInteger inventory = new AtomicInteger(1000);

    /** 是否模拟回调失败（用于测试重试和死信队列） */
    private volatile boolean simulateCallbackFail = false;

    /**
     * 创建订单（扣减库存）
     */
    public MockOrder createOrder(String userId, BigDecimal amount, long timeoutMs) {
        MockOrder order = new MockOrder();
        order.setOrderId("ORDER_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        order.setUserId(userId);
        order.setAmount(amount);
        order.setStatus(0);
        order.setCreateTime(LocalDateTime.now());
        order.setExpectTimeoutTime(order.getCreateTime().plusNanos(timeoutMs * 1_000_000));

        // 扣减库存
        int remaining = inventory.decrementAndGet();
        log.info("[订单服务] 创建订单: orderId={}, userId={}, amount={}, 剩余库存={}",
                order.getOrderId(), userId, amount, remaining);

        orders.put(order.getOrderId(), order);
        return order;
    }

    /**
     * 超时取消订单（回滚库存）
     */
    public MockOrder timeoutCancelOrder(String orderId, String reason, Long triggerDelayMs) {
        MockOrder order = orders.get(orderId);
        if (order == null) {
            log.warn("[订单服务] 订单不存在: orderId={}", orderId);
            return null;
        }

        if (order.getStatus() != 0) {
            log.warn("[订单服务] 订单状态非待支付，跳过取消: orderId={}, status={}",
                    orderId, order.getStatus());
            return order;
        }

        // 更新订单状态
        order.setStatus(3);
        order.setActualTimeoutTime(LocalDateTime.now());
        order.setCancelReason(reason);
        order.setTriggerDelayMs(triggerDelayMs);

        // 回滚库存
        int remaining = inventory.incrementAndGet();
        log.info("[订单服务] 超时取消订单: orderId={}, reason={}, triggerDelayMs={}, 回滚后库存={}",
                orderId, reason, triggerDelayMs, remaining);

        return order;
    }

    /**
     * 手动取消订单
     */
    public MockOrder manualCancelOrder(String orderId, String reason) {
        MockOrder order = orders.get(orderId);
        if (order == null) {
            return null;
        }
        order.setStatus(2);
        order.setCancelReason(reason);
        inventory.incrementAndGet();
        log.info("[订单服务] 手动取消订单: orderId={}, reason={}", orderId, reason);
        return order;
    }

    public MockOrder getOrder(String orderId) {
        return orders.get(orderId);
    }

    public List<MockOrder> listOrders() {
        return new ArrayList<>(orders.values());
    }

    public int getInventory() {
        return inventory.get();
    }

    public void incrementRetryCount(String orderId) {
        MockOrder order = orders.get(orderId);
        if (order != null) {
            order.setCallbackRetryCount(order.getCallbackRetryCount() + 1);
        }
    }

    public void setSimulateCallbackFail(boolean flag) {
        this.simulateCallbackFail = flag;
        log.info("[订单服务] 回调失败模拟: {}", flag ? "已开启" : "已关闭");
    }

    public boolean isSimulateCallbackFail() {
        return simulateCallbackFail;
    }

    /**
     * 重置所有数据
     */
    public void reset() {
        orders.clear();
        inventory.set(1000);
        simulateCallbackFail = false;
        log.info("[订单服务] 数据已重置");
    }
}
