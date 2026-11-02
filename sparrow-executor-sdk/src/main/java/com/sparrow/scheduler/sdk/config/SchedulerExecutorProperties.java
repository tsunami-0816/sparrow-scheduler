package com.sparrow.scheduler.sdk.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 执行器SDK配置属性
 * <p>
 * 配置项前缀：sparrow.executor
 *
 * @author Sparrow Scheduler Team
 * @version 2.0.0
 */
@Data
@ConfigurationProperties(prefix = "sparrow.executor")
public class SchedulerExecutorProperties {

    /**
     * 调度中心地址（必填）
     * 示例：http://localhost:8080
     */
    private String adminAddress;

    /**
     * 应用名称（必填）
     * 作为执行器的唯一标识
     */
    private String appName;

    /**
     * 执行器HTTP端口（默认：9999）
     */
    private Integer port = 9999;

    /**
     * 权重（用于负载均衡，默认：1）
     */
    private Integer weight = 1;

    /**
     * 应用描述
     */
    private String appDesc;

    /**
     * 是否启用执行器（默认：true）
     */
    private Boolean enabled = true;

    /**
     * 心跳间隔（毫秒，默认：30000）
     */
    private Long heartbeatInterval = 30000L;

    // ==================== 线程池配置 ====================

    /**
     * 任务执行核心线程数（默认：CPU核心数）
     */
    private Integer corePoolSize = Runtime.getRuntime().availableProcessors();

    /**
     * 任务执行最大线程数（默认：CPU核心数 * 2）
     */
    private Integer maxPoolSize = Runtime.getRuntime().availableProcessors() * 2;

    /**
     * 空闲线程存活时间（秒，默认：60）
     */
    private Long keepAliveTime = 60L;

    /**
     * 任务队列容量（默认：1000）
     */
    private Integer queueCapacity = 1000;

    /**
     * 默认执行超时时间（秒，默认：300）
     */
    private Integer defaultTimeout = 300;

    // ==================== 注解配置 ====================

    /**
     * 是否启用注解扫描（默认：true）
     */
    private Boolean jobScanEnabled = true;

    /**
     * 注解扫描包路径（可选，不配置则扫描所有包）
     */
    private String[] scanBasePackages;

    // ==================== HTTP配置 ====================

    /**
     * HTTP接口路径前缀（默认：/api）
     */
    private String contextPath = "";

    /**
     * 是否启用HTTP服务端（默认：true）
     */
    private Boolean httpEnabled = true;

    // ==================== 兼容旧配置 ====================

    /**
     * 执行器ID（废弃，使用appName）
     */
    @Deprecated
    private String executorId;

    /**
     * 执行器名称（废弃，使用appName）
     */
    @Deprecated
    private String executorName;

    /**
     * 日志保留天数（默认：30）
     */
    @Deprecated
    private Long logRetentionDays = 30L;
}
