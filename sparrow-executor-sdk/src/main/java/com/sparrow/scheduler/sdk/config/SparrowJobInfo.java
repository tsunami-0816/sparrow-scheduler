package com.sparrow.scheduler.sdk.config;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.lang.reflect.Method;

/**
 * 任务信息
 * <p>
 * 封装被 @SparrowJob 注解的方法信息
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SparrowJobInfo {

    /**
     * 任务名称（唯一标识）
     */
    private String name;

    /**
     * 任务描述
     */
    private String description;

    /**
     * 任务分组
     */
    private String group;

    /**
     * 是否启用
     */
    private boolean enabled;

    /**
     * Bean名称
     */
    private String beanName;

    /**
     * Bean实例
     */
    private Object bean;

    /**
     * 方法
     */
    private Method method;

    /**
     * 参数类型列表
     */
    private Class<?>[] parameterTypes;

    /**
     * 参数数量
     */
    public int getParameterCount() {
        return parameterTypes != null ? parameterTypes.length : 0;
    }
}
