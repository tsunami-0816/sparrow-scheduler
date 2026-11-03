package com.sparrow.scheduler.admin.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 初始化管理员账号配置
 */
@Data
@Component
@ConfigurationProperties(prefix = "sparrow.security.init")
public class InitProperties {

    /**
     * 管理员用户名
     */
    private String username = "admin";

    /**
     * 管理员密码（明文，启动时自动加密存储）
     * <p>
     * ⚠️ 生产环境必须通过 {@code sparrow.security.init.password} 配置，
     * 留空或使用弱密码（123456/admin/password 等）时 DataInitializer 会打 WARN 提醒。
     */
    private String password = "";

    /**
     * 管理员角色
     */
    private String role = "ADMIN";
}
