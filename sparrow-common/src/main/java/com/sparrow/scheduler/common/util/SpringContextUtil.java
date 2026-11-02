package com.sparrow.scheduler.common.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Spring上下文工具类
 * <p>
 * 实现ApplicationContextAware接口，用于在非Spring管理的类中获取Bean。
 * 提供多种获取Bean的方法，支持按类型、名称获取。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Component
public class SpringContextUtil implements ApplicationContextAware {

    /**
     * Spring应用上下文
     */
    private static ApplicationContext applicationContext;

    /**
     * Spring环境配置
     */
    private static Environment environment;

    /**
     * 设置ApplicationContext
     *
     * @param applicationContext Spring应用上下文
     */
    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        SpringContextUtil.applicationContext = applicationContext;
        SpringContextUtil.environment = applicationContext.getEnvironment();
        log.info("SpringContextUtil initialized successfully");
    }

    // ==================== 获取Bean方法 ====================

    /**
     * 按类型获取Bean
     *
     * @param clazz Bean类型
     * @param <T>   Bean类型参数
     * @return Bean实例
     */
    public static <T> T getBean(Class<T> clazz) {
        assertContextInitialized();
        return applicationContext.getBean(clazz);
    }

    /**
     * 按名称获取Bean
     *
     * @param beanName Bean名称
     * @return Bean实例
     */
    public static Object getBean(String beanName) {
        assertContextInitialized();
        return applicationContext.getBean(beanName);
    }

    /**
     * 按名称和类型获取Bean
     *
     * @param beanName Bean名称
     * @param clazz    Bean类型
     * @param <T>      Bean类型参数
     * @return Bean实例
     */
    public static <T> T getBean(String beanName, Class<T> clazz) {
        assertContextInitialized();
        return applicationContext.getBean(beanName, clazz);
    }

    /**
     * 获取指定类型的所有Bean
     *
     * @param clazz Bean类型
     * @param <T>   Bean类型参数
     * @return Bean映射（key=beanName, value=beanInstance）
     */
    public static <T> Map<String, T> getBeansOfType(Class<T> clazz) {
        assertContextInitialized();
        return applicationContext.getBeansOfType(clazz);
    }

    /**
     * 获取指定类型的Bean名称列表
     *
     * @param clazz Bean类型
     * @param <T>   Bean类型参数
     * @return Bean名称数组
     */
    public static <T> String[] getBeanNamesForType(Class<T> clazz) {
        assertContextInitialized();
        return applicationContext.getBeanNamesForType(clazz);
    }

    /**
     * 判断Bean是否存在
     *
     * @param beanName Bean名称
     * @return 是否存在
     */
    public static boolean containsBean(String beanName) {
        assertContextInitialized();
        return applicationContext.containsBean(beanName);
    }

    /**
     * 判断Bean是否为单例
     *
     * @param beanName Bean名称
     * @return 是否为单例
     */
    public static boolean isSingleton(String beanName) {
        assertContextInitialized();
        return applicationContext.isSingleton(beanName);
    }

    // ==================== 环境配置方法 ====================

    /**
     * 获取Spring环境配置
     *
     * @return Environment实例
     */
    public static Environment getEnvironment() {
        assertContextInitialized();
        return environment;
    }

    /**
     * 获取配置属性值
     *
     * @param key 配置键
     * @return 配置值
     */
    public static String getProperty(String key) {
        assertContextInitialized();
        return environment.getProperty(key);
    }

    /**
     * 获取配置属性值（带默认值）
     *
     * @param key          配置键
     * @param defaultValue 默认值
     * @return 配置值
     */
    public static String getProperty(String key, String defaultValue) {
        assertContextInitialized();
        return environment.getProperty(key, defaultValue);
    }

    /**
     * 获取配置属性值（指定类型）
     *
     * @param key        配置键
     * @param targetType 目标类型
     * @param <T>        目标类型参数
     * @return 配置值
     */
    public static <T> T getProperty(String key, Class<T> targetType) {
        assertContextInitialized();
        return environment.getProperty(key, targetType);
    }

    /**
     * 获取配置属性值（指定类型，带默认值）
     *
     * @param key          配置键
     * @param targetType   目标类型
     * @param defaultValue 默认值
     * @param <T>          目标类型参数
     * @return 配置值
     */
    public static <T> T getProperty(String key, Class<T> targetType, T defaultValue) {
        assertContextInitialized();
        return environment.getProperty(key, targetType, defaultValue);
    }

    /**
     * 判断是否包含配置属性
     *
     * @param key 配置键
     * @return 是否包含
     */
    public static boolean containsProperty(String key) {
        assertContextInitialized();
        return environment.containsProperty(key);
    }

    // ==================== 应用上下文方法 ====================

    /**
     * 获取ApplicationContext
     *
     * @return ApplicationContext实例
     */
    public static ApplicationContext getApplicationContext() {
        assertContextInitialized();
        return applicationContext;
    }

    /**
     * 获取当前激活的Profile
     *
     * @return Profile数组
     */
    public static String[] getActiveProfiles() {
        assertContextInitialized();
        return environment.getActiveProfiles();
    }

    /**
     * 获取默认Profile
     *
     * @return 默认Profile数组
     */
    public static String[] getDefaultProfiles() {
        assertContextInitialized();
        return environment.getDefaultProfiles();
    }

    /**
     * 判断Profile是否激活
     *
     * @param profile Profile名称
     * @return 是否激活
     */
    public static boolean matchesProfiles(String... profile) {
        assertContextInitialized();
        return environment.matchesProfiles(profile);
    }

    /**
     * 检查Bean是否存在于上下文中
     *
     * @param beanName Bean名称
     * @return 是否存在
     */
    public static boolean beanExists(String beanName) {
        assertContextInitialized();
        try {
            applicationContext.getBean(beanName);
            return true;
        } catch (NoSuchBeanDefinitionException e) {
            return false;
        }
    }

    // ==================== 私有方法 ====================

    /**
     * 断言上下文已初始化
     */
    private static void assertContextInitialized() {
        if (applicationContext == null) {
            throw new IllegalStateException(
                    "SpringContextUtil not initialized. " +
                    "Ensure that this class is scanned by Spring or manually set the ApplicationContext."
            );
        }
    }
}
