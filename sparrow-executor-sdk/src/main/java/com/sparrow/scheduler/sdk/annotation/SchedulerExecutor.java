package com.sparrow.scheduler.sdk.annotation;

import java.lang.annotation.*;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface SchedulerExecutor {

    String executorId() default "";

    String executorName() default "";

    String adminAddress() default "";
}
