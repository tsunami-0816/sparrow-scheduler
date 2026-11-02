package com.sparrow.scheduler.admin.config;

import com.sparrow.scheduler.admin.security.JwtInterceptor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.concurrent.*;

/**
 * Web 配置类
 * <p>
 * 配置通用 RestTemplate、JWT 拦截器、以及延时消息回调专用的
 * 超时 RestTemplate + 隔离线程池。
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final JwtInterceptor jwtInterceptor;

    /**
     * 通用 RestTemplate（其他轻量场景使用，默认超时）
     */
    @Bean
    public RestTemplate restTemplate() {
        return new RestTemplate();
    }

    // ==================== 延时消息回调专用 Bean ====================

    /**
     * 延时消息回调专用 HTTP 超时配置：
     * 连接超时 5s，读取超时 15s。避免业务方接口慢把整个线程池拖死。
     */
    @Bean("callbackClientFactory")
    public ClientHttpRequestFactory callbackClientFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(15000);
        log.info("[HttpClientConfig] 回调专用 RestTemplate 超时配置: connect=5000ms, read=15000ms");
        return factory;
    }

    /**
     * 延时消息回调专用 RestTemplate，注入上方的超时 ClientFactory
     */
    @Bean("callbackRestTemplate")
    public RestTemplate callbackRestTemplate(@Qualifier("callbackClientFactory") ClientHttpRequestFactory factory) {
        return new RestTemplate(factory);
    }

    /**
     * 延时消息回调专用线程池（与主调度线程池彻底隔离）
     * - 核心线程：16
     * - 最大线程：64
     * - 队列长度：1024
     * - 拒绝策略：CallerRunsPolicy（队列满时由时间轮调度线程自己跑，起背压作用）
     */
    @Bean("callbackExecutorService")
    public ThreadPoolExecutor callbackExecutorService() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                16,
                64,
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(1024),
                r -> {
                    Thread t = new Thread(r, "sparrow-callback-" + r.hashCode());
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.CallerRunsPolicy()
        );
        log.info("[HttpClientConfig] 回调专用线程池初始化: core=16, max=64, queue=1024, policy=CallerRuns");
        return executor;
    }

    /**
     * 注册 JWT 拦截器
     * 拦截 /api/** 路径，放行登录、回调、执行器注册等接口
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(jwtInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(
                        // 登录接口
                        "/api/auth/login",
                        // 任务回调接口（执行器调用，无需鉴权）
                        "/api/callback/**",
                        // 延时消息回调（执行器调用，无需鉴权）
                        "/api/notify/**",
                        // 监控端点
                        "/actuator/**",
                        // 错误页
                        "/error"
                );
    }
}
