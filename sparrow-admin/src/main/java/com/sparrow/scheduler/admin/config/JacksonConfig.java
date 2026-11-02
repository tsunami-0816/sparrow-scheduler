package com.sparrow.scheduler.admin.config;

import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Jackson 全局配置
 * <p>
 * 将 Long 类型序列化为 String，避免雪花ID（19位）传到前端 JavaScript 时精度丢失
 * （JS Number 最大安全整数为 2^53-1，约16位）
 * <p>
 * 注意：使用 serializerByType 而不是 modules()，避免覆盖 Spring Boot 默认注册的
 * jackson-datatype-jsr310（LocalDateTime 序列化）等模块。
 */
@Configuration
public class JacksonConfig {

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer longToStringCustomizer() {
        return builder -> {
            builder.serializerByType(Long.class, ToStringSerializer.instance);
            builder.serializerByType(Long.TYPE, ToStringSerializer.instance);
        };
    }
}
