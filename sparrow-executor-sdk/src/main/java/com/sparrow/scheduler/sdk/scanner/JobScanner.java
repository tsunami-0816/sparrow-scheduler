package com.sparrow.scheduler.sdk.scanner;

import com.sparrow.scheduler.sdk.annotation.SparrowJob;
import com.sparrow.scheduler.sdk.config.SchedulerExecutorProperties;
import com.sparrow.scheduler.sdk.config.SparrowJobInfo;
import com.sparrow.scheduler.sdk.registry.JobRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;

/**
 * 任务注解扫描器
 * <p>
 * 扫描所有 @SparrowJob 注解的方法，注册为任务处理器。
 * 支持零侵入接入，业务方只需添加注解即可完成接入。
 *
 * @author Sparrow Scheduler Team
 * @version 2.0.0
 */
@Slf4j
@Component
public class JobScanner {

    @Autowired
    private ApplicationContext applicationContext;

    private final JobRegistry jobRegistry;
    private final SchedulerExecutorProperties properties;

    /**
     * 构造函数（用于自动配置）
     */
    public JobScanner(JobRegistry jobRegistry, SchedulerExecutorProperties properties) {
        this.jobRegistry = jobRegistry;
        this.properties = properties;
    }

    /**
     * 执行扫描并注册所有注解的任务
     */
    public void scan() {
        if (applicationContext == null) {
            log.error("[任务扫描] ApplicationContext 未初始化");
            return;
        }

        log.info("[任务扫描] 开始扫描 @SparrowJob 注解...");

        String[] allBeanNames = applicationContext.getBeanDefinitionNames();
        int count = 0;

        for (String beanName : allBeanNames) {
            try {
                Object bean = applicationContext.getBean(beanName);
                Class<?> beanClass = bean.getClass();

                // 扫描所有方法
                for (Method method : beanClass.getDeclaredMethods()) {
                    SparrowJob annotation = method.getAnnotation(SparrowJob.class);
                    if (annotation != null) {
                        // 构建任务信息
                        String taskName = StringUtils.hasText(annotation.name())
                                ? annotation.name()
                                : beanClass.getSimpleName() + "." + method.getName();

                        // 验证方法参数
                        validateMethodSignature(method);

                        SparrowJobInfo jobInfo = SparrowJobInfo.builder()
                                .name(taskName)
                                .description(annotation.description())
                                .group(annotation.group())
                                .enabled(annotation.enabled())
                                .beanName(beanName)
                                .bean(bean)
                                .method(method)
                                .parameterTypes(method.getParameterTypes())
                                .build();

                        jobRegistry.register(jobInfo);
                        count++;

                        log.info("[任务扫描] 注册任务: name={}, bean={}, method={}, params={}",
                                taskName, beanClass.getSimpleName(), method.getName(),
                                method.getParameterCount());
                    }
                }
            } catch (Exception e) {
                log.warn("[任务扫描] 扫描Bean异常: beanName={}, error={}", beanName, e.getMessage());
            }
        }

        log.info("[任务扫描] 扫描完成，共注册 {} 个任务", count);

        if (count == 0) {
            log.warn("[任务扫描] 未找到任何 @SparrowJob 注解的方法");
        }
    }

    /**
     * 验证方法签名
     * <p>
     * 支持的参数形式：
     * - 无参数
     * - 单个String参数（接收任务参数）
     * - (String, Integer) 参数（任务参数 + 分片索引）
     * - (String, Integer, Integer) 参数（任务参数 + 分片索引 + 总分片数）
     */
    private void validateMethodSignature(Method method) {
        Class<?>[] paramTypes = method.getParameterTypes();
        
        if (paramTypes.length > 3) {
            throw new IllegalArgumentException("任务方法最多支持3个参数: " + method.getName());
        }

        if (paramTypes.length >= 1 && !String.class.isAssignableFrom(paramTypes[0])) {
            throw new IllegalArgumentException("任务方法第一个参数必须是String类型: " + method.getName());
        }

        if (paramTypes.length >= 2 && !Integer.class.isAssignableFrom(paramTypes[1]) 
                && !int.class.isAssignableFrom(paramTypes[1])) {
            throw new IllegalArgumentException("任务方法第二个参数必须是int类型（分片索引）: " + method.getName());
        }

        if (paramTypes.length >= 3 && !Integer.class.isAssignableFrom(paramTypes[2]) 
                && !int.class.isAssignableFrom(paramTypes[2])) {
            throw new IllegalArgumentException("任务方法第三个参数必须是int类型（总分片数）: " + method.getName());
        }
    }

    /**
     * 获取已注册的任务数量
     */
    public int getRegisteredCount() {
        return jobRegistry.size();
    }
}
