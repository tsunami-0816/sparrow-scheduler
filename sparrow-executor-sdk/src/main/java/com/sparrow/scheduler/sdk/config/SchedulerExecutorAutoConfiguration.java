package com.sparrow.scheduler.sdk.config;

import com.sparrow.scheduler.sdk.controller.JobController;
import com.sparrow.scheduler.sdk.executor.ExecutionResult;
import com.sparrow.scheduler.sdk.executor.JobExecutor;
import com.sparrow.scheduler.sdk.registry.ExecutorRegistry;
import com.sparrow.scheduler.sdk.registry.HeartbeatThread;
import com.sparrow.scheduler.sdk.registry.JobRegistry;
import com.sparrow.scheduler.sdk.scanner.JobScanner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 执行器SDK自动配置
 * <p>
 * 自动完成以下功能：
 * 1. 注册注解扫描
 * 2. 启动HTTP服务端
 * 3. 开启执行器注册与心跳
 * 4. 初始化任务执行线程池
 *
 * @author Sparrow Scheduler Team
 * @version 2.0.0
 */
@Slf4j
@Configuration
@EnableScheduling
@EnableConfigurationProperties(SchedulerExecutorProperties.class)
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "sparrow.executor", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SchedulerExecutorAutoConfiguration {

    private final SchedulerExecutorProperties properties;

    // 心跳线程
    private HeartbeatThread heartbeatThread;

    // 心跳线程池
    private ExecutorService heartbeatExecutorService;

    /**
     * 任务注册中心
     */
    @Bean
    public JobRegistry jobRegistry() {
        return new JobRegistry();
    }

    /**
     * 任务注解扫描器
     */
    @Bean
    public JobScanner jobScanner(JobRegistry jobRegistry) {
        return new JobScanner(jobRegistry, properties);
    }

    /**
     * 任务执行器
     */
    @Bean
    public JobExecutor jobExecutor(JobRegistry jobRegistry) {
        log.info("[自动配置] 初始化任务执行器: corePoolSize={}, maxPoolSize={}",
                properties.getCorePoolSize(), properties.getMaxPoolSize());
        return new JobExecutor(jobRegistry, properties);
    }

    /**
     * 执行器注册器
     */
    @Bean
    public ExecutorRegistry executorRegistry() {
        log.info("[自动配置] 初始化执行器注册器");
        return new ExecutorRegistry(properties);
    }

    /**
     * 任务执行HTTP接口
     */
    @Bean
    @ConditionalOnProperty(prefix = "sparrow.executor", name = "http-enabled", havingValue = "true", matchIfMissing = true)
    public JobController jobController(JobExecutor jobExecutor, JobRegistry jobRegistry) {
        log.info("[自动配置] 初始化任务执行HTTP接口: port={}", properties.getPort());
        return new JobController(jobExecutor, jobRegistry, properties);
    }

    /**
     * 执行器生命周期管理
     * <p>
     * 负责启动扫描、注册、心跳等功能
     */
    @Bean
    public ExecutorLifecycle executorLifecycle(JobScanner jobScanner, 
                                                ExecutorRegistry registry,
                                                JobExecutor jobExecutor) {
        return new ExecutorLifecycle(jobScanner, registry, jobExecutor);
    }

    /**
     * 执行器生命周期管理内部类
     */
    public class ExecutorLifecycle {

        private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ExecutorLifecycle.class);

        private final JobScanner jobScanner;
        private final ExecutorRegistry registry;
        private final JobExecutor jobExecutor;

        public ExecutorLifecycle(JobScanner jobScanner, ExecutorRegistry registry, 
                                  JobExecutor jobExecutor) {
            this.jobScanner = jobScanner;
            this.registry = registry;
            this.jobExecutor = jobExecutor;
            start();
        }

        /**
         * 启动执行器
         */
        private void start() {
            log.info("[执行器启动] ========== 开始启动执行器 ==========");

            // 1. 扫描注解任务
            if (properties.getJobScanEnabled()) {
                try {
                    jobScanner.scan();
                } catch (Exception e) {
                    log.warn("[执行器启动] 任务扫描异常: {}", e.getMessage());
                }
            }

            // 2. 向调度中心注册
            boolean registered = false;
            if (properties.getAdminAddress() != null && !properties.getAdminAddress().isEmpty()) {
                try {
                    registered = registry.register();
                    if (registered) {
                        log.info("[执行器启动] 注册成功: appName={}, address={}",
                                properties.getAppName(), registry.getNodeAddress());
                    } else {
                        log.warn("[执行器启动] 注册失败，将通过心跳重试");
                    }
                } catch (Exception e) {
                    log.warn("[执行器启动] 注册异常，将通过心跳重试: {}", e.getMessage());
                }
            } else {
                log.info("[执行器启动] 未配置admin-address，跳过注册");
            }

            // 3. 启动心跳线程
            if (registered || properties.getAdminAddress() != null) {
                try {
                    startHeartbeatThread();
                } catch (Exception e) {
                    log.warn("[执行器启动] 心跳线程启动异常: {}", e.getMessage());
                }
            }

            log.info("[执行器启动] ========== 启动完成: appName={}, port={}, jobCount={} ==========",
                    properties.getAppName(), properties.getPort(), jobScanner.getRegisteredCount());
        }

        /**
         * 启动心跳线程
         */
        private void startHeartbeatThread() {
            heartbeatThread = new HeartbeatThread(registry, properties);
            heartbeatExecutorService = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "sparrow-heartbeat");
                t.setDaemon(true);
                return t;
            });
            heartbeatExecutorService.submit(heartbeatThread);
            log.info("[执行器启动] 心跳线程已启动: interval={}ms", properties.getHeartbeatInterval());
        }

        /**
         * 优雅关闭
         */
        @PreDestroy
        public void shutdown() {
            log.info("[执行器关闭] ========== 开始优雅关闭 ==========");

            // 1. 停止心跳线程
            if (heartbeatThread != null) {
                try {
                    heartbeatThread.stop();
                } catch (Exception e) {
                    log.warn("[执行器关闭] 停止心跳线程异常: {}", e.getMessage());
                }
            }

            if (heartbeatExecutorService != null) {
                heartbeatExecutorService.shutdown();
                try {
                    if (!heartbeatExecutorService.awaitTermination(5, TimeUnit.SECONDS)) {
                        heartbeatExecutorService.shutdownNow();
                    }
                } catch (InterruptedException e) {
                    heartbeatExecutorService.shutdownNow();
                    Thread.currentThread().interrupt();
                }
            }

            // 2. 向调度中心注销
            if (registry.isRegistered()) {
                try {
                    registry.unregister();
                } catch (Exception e) {
                    log.warn("[执行器关闭] 注销异常: {}", e.getMessage());
                }
            }

            // 3. 关闭任务执行器
            try {
                jobExecutor.shutdown();
            } catch (Exception e) {
                log.warn("[执行器关闭] 关闭任务执行器异常: {}", e.getMessage());
            }

            log.info("[执行器关闭] ========== 关闭完成 ==========");
        }
    }
}
