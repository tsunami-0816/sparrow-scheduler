package com.sparrow.scheduler.sdk.config;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.lang.reflect.Method;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaskInfo {

    private String taskId;

    private String taskGroup;

    private String description;

    private boolean enabled;

    private String beanName;

    private String methodName;

    private Class<?> beanClass;

    private Method method;
}
