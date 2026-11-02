package com.sparrow.scheduler.admin.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * JWT 配置属性
 */
@Data
@Component
@ConfigurationProperties(prefix = "sparrow.security.jwt")
public class JwtProperties {

    /**
     * JWT 签名密钥（至少 256 位）
     */
    private String secret = "sparrow-scheduler-jwt-secret-key-2024-must-be-at-least-256-bits-long";

    /**
     * Token 有效期（秒），默认 24 小时
     */
    private long expiration = 86400;

    /**
     * 请求头名称
     */
    private String header = "Authorization";

    /**
     * Token 前缀
     */
    private String tokenPrefix = "Bearer";
}
