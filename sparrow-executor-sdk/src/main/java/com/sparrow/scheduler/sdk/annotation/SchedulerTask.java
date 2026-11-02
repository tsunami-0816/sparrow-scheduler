package com.sparrow.scheduler.sdk.annotation;

import java.lang.annotation.*;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface SchedulerTask {

    String value() default "";

    String taskGroup() default "DEFAULT";

    String description() default "";

    boolean enable() default true;
}
