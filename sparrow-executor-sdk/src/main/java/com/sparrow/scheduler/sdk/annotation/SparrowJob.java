package com.sparrow.scheduler.sdk.annotation;

import java.lang.annotation.*;

/**
 * 任务处理器注解
 * <p>
 * 标注在业务方法上，自动注册为调度中心的任务处理器。
 * 支持零侵入接入，业务方只需添加此注解即可完成接入。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface SparrowJob {

    /**
     * 任务名称（唯一标识）
     * <p>
     * 用于调度中心匹配和调用，建议使用业务相关的名称。
     * 如果为空，则使用 类名.方法名 作为默认值。
     */
    String name() default "";

    /**
     * 任务描述
     */
    String description() default "";

    /**
     * 任务分组
     */
    String group() default "DEFAULT";

    /**
     * 是否启用
     */
    boolean enabled() default true;
}
