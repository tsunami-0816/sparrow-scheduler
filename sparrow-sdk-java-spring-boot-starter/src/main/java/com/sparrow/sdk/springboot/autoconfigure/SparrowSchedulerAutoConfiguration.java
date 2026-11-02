package com.sparrow.sdk.springboot.autoconfigure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sparrow.sdk.springboot.aop.SparrowDelayAspect;
import com.sparrow.sdk.springboot.client.DelayMessageClient;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Spring Boot 3.x Auto-Configuration
 * 需要在 META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports 注册。
 * 开关：{@code sparrow.sdk.enabled=true}（默认开启）
 */
@AutoConfiguration
@EnableConfigurationProperties(SparrowSchedulerProperties.class)
@ConditionalOnProperty(prefix = "sparrow.sdk", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SparrowSchedulerAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(ObjectMapper.class)
    public ObjectMapper sparrowObjectMapper() {
        return new ObjectMapper();
    }

    @Bean
    @ConditionalOnMissingBean
    public DelayMessageClient delayMessageClient(SparrowSchedulerProperties properties,
                                                 ObjectMapper mapper) {
        return new DelayMessageClient(properties, mapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public SparrowDelayAspect sparrowDelayAspect(DelayMessageClient client, ObjectMapper mapper) {
        return new SparrowDelayAspect(client, mapper);
    }
}
