package com.sparrow.sdk.springboot.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.concurrent.TimeUnit;

/**
 * Sparrow Scheduler 声明式延时消息注解（AOP 驱动）
 * <p>
 * 用法示例:
 * <pre>{@code
 * @Service
 * public class OrderService {
 *     // 创建订单后，30 分钟后触发「超时未支付自动关单」
 *     @SparrowDelay(topic = "order_timeout_close", delay = 30, timeUnit = TimeUnit.MINUTES)
 *     public OrderDTO createOrder(CreateOrderCmd cmd) {
 *         // ... 本地业务逻辑 ...
 *         return savedOrder;  // 返回值会被序列化为消息 body；也可以通过 bodySpEL 指定
 *     }
 * }
 * }</pre>
 *
 * @author Sparrow Scheduler Team
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface SparrowDelay {

    /**
     * 消息主题（必填）
     */
    String topic();

    /**
     * 延时时长（默认 1，配合 timeUnit 解释）
     */
    long delay() default 1L;

    /**
     * 延时单位（默认秒）
     */
    TimeUnit timeUnit() default TimeUnit.SECONDS;

    /**
     * 【可选】回调 URL（消息到期后 Sparrow Scheduler 将向该 URL 发 HTTP POST）
     * 为空表示不启用回调；生产建议结合配置中心动态注入。
     */
    String callbackUrl() default "";

    /**
     * 【可选】指定消息体（SpEL 表达式）。
     * <ul>
     *     <li>为空时：默认取被注解方法的返回值（若返回值为 void / null 则 body 为空 JSON）</li>
     *     <li>示例：{@code "#order.orderId"} 表示取入参名为 order 的对象的 orderId 字段</li>
     *     <li>示例：{@code "#result.id + '_' + #cmd.userId"} —— #result 代表方法返回值</li>
     * </ul>
     */
    String bodySpEL() default "";

    /**
     * 【可选】命名空间 ID（0 = 使用全局默认 namespace）
     */
    long namespaceId() default 0L;

    /**
     * 【可选】失败时是否抛出异常中断主流程。
     * 默认 false：延时消息提交失败只打 warn 日志，不影响主业务返回。
     */
    boolean failFast() default false;
}
