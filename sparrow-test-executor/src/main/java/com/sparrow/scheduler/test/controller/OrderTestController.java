package com.sparrow.scheduler.test.controller;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.sparrow.scheduler.test.model.MockOrder;
import com.sparrow.scheduler.test.service.AdminApiClient;
import com.sparrow.scheduler.test.service.MockOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 订单超时取消场景测试
 * <p>
 * 验证流程：
 * <ol>
 *   <li>调用 /create 接口创建订单，同时投递30秒延时消息</li>
 *   <li>调度中心在30秒后触发回调，调用 /callback 接口</li>
 *   <li>回调处理：取消订单、回滚库存、打印触发误差</li>
 *   <li>开启 /simulate-fail 后，回调返回失败，验证重试和死信队列</li>
 * </ol>
 */
@Slf4j
@RestController
@RequestMapping("/api/test/order")
@RequiredArgsConstructor
public class OrderTestController {

    private final MockOrderService orderService;
    private final AdminApiClient adminApiClient;

    @Value("${test.scenario.executor-callback-url:http://localhost:9999}")
    private String callbackBaseUrl;

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final long DEFAULT_TIMEOUT_MS = 30_000L;

    /**
     * 创建订单 + 投递30秒延时消息
     */
    @PostMapping("/create")
    public Map<String, Object> createOrder(@RequestBody Map<String, Object> request) {
        String userId = (String) request.getOrDefault("userId", "user_001");
        BigDecimal amount = new BigDecimal(request.getOrDefault("amount", "99.00").toString());
        long timeoutMs = request.containsKey("timeoutMs") ?
                Long.parseLong(request.get("timeoutMs").toString()) : DEFAULT_TIMEOUT_MS;

        // 1. 创建订单（扣减库存）
        MockOrder order = orderService.createOrder(userId, amount, timeoutMs);

        // 2. 构造消息体
        Map<String, Object> messageBody = new HashMap<>();
        messageBody.put("orderId", order.getOrderId());
        messageBody.put("userId", order.getUserId());
        messageBody.put("amount", order.getAmount());
        messageBody.put("createTime", order.getCreateTime().format(FMT));

        // 3. 投递延时消息到调度中心
        String callbackUrl = callbackBaseUrl + "/api/test/order/callback";
        Long msgId = adminApiClient.submitDelayMessage(
                "order-timeout",
                order.getOrderId(),
                JSONUtil.toJsonStr(messageBody),
                timeoutMs,
                callbackUrl,
                3
        );

        order.setMsgId(msgId);

        log.info("[订单超时测试] 创建订单成功: orderId={}, amount={}, timeoutMs={}, msgId={}",
                order.getOrderId(), amount, timeoutMs, msgId);
        log.info("[订单超时测试] 预期超时时间: {}", order.getExpectTimeoutTime().format(FMT));

        Map<String, Object> result = new HashMap<>();
        result.put("orderId", order.getOrderId());
        result.put("msgId", msgId);
        result.put("amount", amount);
        result.put("expectTimeoutTime", order.getExpectTimeoutTime().format(FMT));
        result.put("message", "订单已创建，" + (timeoutMs / 1000) + "秒后将自动取消");
        return result;
    }

    /**
     * 延时消息回调接口
     * <p>
     * 调度中心在延时消息到期后调用此接口。
     * 如果返回非200状态码，调度中心会重试。
     */
    @PostMapping("/callback")
    public ResponseEntity<Map<String, Object>> callback(@RequestBody Map<String, Object> callbackData) {
        String orderId = (String) callbackData.get("bizId");
        String body = (String) callbackData.get("body");
        String expectTriggerTime = (String) callbackData.get("expectTriggerTime");
        String actualTriggerTime = (String) callbackData.get("actualTriggerTime");

        log.info("[订单超时测试] ========== 收到延时消息回调 ==========");
        log.info("[订单超时测试] orderId={}", orderId);
        log.info("[订单超时测试] 预期触发时间: {}", expectTriggerTime);
        log.info("[订单超时测试] 实际触发时间: {}", actualTriggerTime);

        // 计算触发误差
        long triggerDelayMs = 0;
        try {
            if (expectTriggerTime != null && actualTriggerTime != null) {
                LocalDateTime expect = LocalDateTime.parse(expectTriggerTime.replace(" ", "T"));
                LocalDateTime actual = LocalDateTime.parse(actualTriggerTime.replace(" ", "T"));
                triggerDelayMs = java.time.Duration.between(expect, actual).toMillis();
                log.info("[订单超时测试] 触发误差: {}ms", triggerDelayMs);
            }
        } catch (Exception e) {
            log.warn("[订单超时测试] 计算触发误差失败: {}", e.getMessage());
        }

        // 模拟回调重试计数
        orderService.incrementRetryCount(orderId);
        MockOrder order = orderService.getOrder(orderId);
        int retryCount = order != null ? order.getCallbackRetryCount() : 0;

        // 检查是否模拟失败
        if (orderService.isSimulateCallbackFail()) {
            log.warn("[订单超时测试] 模拟回调失败（第{}次重试），返回500", retryCount);
            Map<String, Object> errorResult = new HashMap<>();
            errorResult.put("success", false);
            errorResult.put("message", "模拟回调失败");
            errorResult.put("retryCount", retryCount);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResult);
        }

        // 正常处理：取消订单、回滚库存
        MockOrder cancelled = orderService.timeoutCancelOrder(orderId, "订单超时未支付，自动取消", triggerDelayMs);

        Map<String, Object> result = new HashMap<>();
        result.put("success", true);
        result.put("message", "订单超时取消成功");
        result.put("orderId", orderId);
        result.put("triggerDelayMs", triggerDelayMs);
        result.put("retryCount", retryCount);
        if (cancelled != null) {
            result.put("orderStatus", cancelled.getStatus());
            result.put("cancelReason", cancelled.getCancelReason());
        }

        log.info("[订单超时测试] 订单取消成功: orderId={}, triggerDelayMs={}ms", orderId, triggerDelayMs);
        log.info("[订单超时测试] ========== 回调处理完成 ==========");

        return ResponseEntity.ok(result);
    }

    /**
     * 查询订单状态
     */
    @GetMapping("/{orderId}")
    public Map<String, Object> getOrder(@PathVariable String orderId) {
        MockOrder order = orderService.getOrder(orderId);
        if (order == null) {
            Map<String, Object> error = new HashMap<>();
            error.put("message", "订单不存在");
            return error;
        }
        Map<String, Object> result = new HashMap<>();
        result.put("orderId", order.getOrderId());
        result.put("userId", order.getUserId());
        result.put("amount", order.getAmount());
        result.put("status", order.getStatus());
        result.put("statusText", getStatusText(order.getStatus()));
        result.put("createTime", order.getCreateTime() != null ? order.getCreateTime().format(FMT) : null);
        result.put("expectTimeoutTime", order.getExpectTimeoutTime() != null ? order.getExpectTimeoutTime().format(FMT) : null);
        result.put("actualTimeoutTime", order.getActualTimeoutTime() != null ? order.getActualTimeoutTime().format(FMT) : null);
        result.put("triggerDelayMs", order.getTriggerDelayMs());
        result.put("callbackRetryCount", order.getCallbackRetryCount());
        result.put("cancelReason", order.getCancelReason());
        result.put("msgId", order.getMsgId());
        return result;
    }

    /**
     * 查询所有订单
     */
    @GetMapping("/list")
    public List<MockOrder> listOrders() {
        return orderService.listOrders();
    }

    /**
     * 开关：模拟回调失败
     */
    @PostMapping("/simulate-fail")
    public Map<String, Object> simulateFail(@RequestBody Map<String, Object> request) {
        boolean enabled = Boolean.parseBoolean(request.getOrDefault("enabled", "false").toString());
        orderService.setSimulateCallbackFail(enabled);
        Map<String, Object> result = new HashMap<>();
        result.put("simulateCallbackFail", enabled);
        result.put("message", enabled ? "已开启回调失败模拟，下次回调将返回500" : "已关闭回调失败模拟");
        return result;
    }

    /**
     * 手动取消订单
     */
    @PostMapping("/{orderId}/cancel")
    public Map<String, Object> cancelOrder(@PathVariable String orderId) {
        MockOrder order = orderService.manualCancelOrder(orderId, "手动取消");
        Map<String, Object> result = new HashMap<>();
        result.put("success", order != null);
        result.put("orderId", orderId);
        return result;
    }

    /**
     * 查询库存
     */
    @GetMapping("/inventory")
    public Map<String, Object> getInventory() {
        Map<String, Object> result = new HashMap<>();
        result.put("inventory", orderService.getInventory());
        result.put("totalOrders", orderService.listOrders().size());
        return result;
    }

    /**
     * 重置所有测试数据
     */
    @PostMapping("/reset")
    public Map<String, Object> reset() {
        orderService.reset();
        Map<String, Object> result = new HashMap<>();
        result.put("message", "数据已重置");
        return result;
    }

    private String getStatusText(Integer status) {
        if (status == null) return "未知";
        return switch (status) {
            case 0 -> "待支付";
            case 1 -> "已支付";
            case 2 -> "已取消";
            case 3 -> "超时取消";
            default -> "未知";
        };
    }
}
