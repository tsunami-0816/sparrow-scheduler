package com.sparrow.scheduler.admin.core.wheel;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 多层时间轮自动配置
 * <p>
 * 负责在应用启动后自动启动时间轮推进，在应用关闭时停止时间轮。
 * 支持两种模式：
 * <ul>
 *   <li>PersistentTimeWheel：持久化模式（需要Redis）</li>
 *   <li>MultiLayerTimeWheel：纯内存模式（Redis不可用时降级）</li>
 * </ul>
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Configuration
public class TimeWheelAutoConfiguration {

    /**
     * 持久化模式启动器（优先使用）
     */
    @Configuration
    @ConditionalOnBean(PersistentTimeWheel.class)
    public static class PersistentTimeWheelConfig {

        @Autowired
        private PersistentTimeWheel timeWheel;

        @Bean
        public ApplicationRunner persistentTimeWheelRunner() {
            return (ApplicationArguments args) -> {
                log.info("Starting PersistentTimeWheel...");
                timeWheel.start();
                log.info("PersistentTimeWheel started successfully, Redis available: {}",
                        timeWheel.isRedisAvailable());
            };
        }

        @Bean
        public Runnable persistentTimeWheelShutdownHook() {
            return () -> {
                log.info("Stopping PersistentTimeWheel...");
                timeWheel.stop();
                log.info("PersistentTimeWheel stopped successfully");
            };
        }
    }

    /**
     * 纯内存模式启动器（降级使用）
     */
    @Configuration
    @ConditionalOnMissingBean(PersistentTimeWheel.class)
    public static class InMemoryTimeWheelConfig {

        @Autowired
        private MultiLayerTimeWheel timeWheel;

        @Bean
        public ApplicationRunner inMemoryTimeWheelRunner() {
            return (ApplicationArguments args) -> {
                log.info("Starting MultiLayerTimeWheel (in-memory mode)...");
                timeWheel.start();
                log.info("MultiLayerTimeWheel started successfully");
            };
        }

        @Bean
        public Runnable inMemoryTimeWheelShutdownHook() {
            return () -> {
                log.info("Stopping MultiLayerTimeWheel...");
                timeWheel.stop();
                log.info("MultiLayerTimeWheel stopped successfully");
            };
        }
    }
}
