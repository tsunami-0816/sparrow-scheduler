package com.sparrow.scheduler.admin.config;

import com.sparrow.scheduler.admin.entity.AdminUser;
import com.sparrow.scheduler.admin.security.InitProperties;
import com.sparrow.scheduler.admin.security.PasswordUtils;
import com.sparrow.scheduler.admin.service.AdminUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * 数据初始化器
 * <p>
 * 应用启动时自动检查并初始化管理员账号。
 * ⚠️ 生产环境必须通过 sparrow.security.init.password 配置强密码，
 * 否则会打印 WARN 提醒。开发环境可使用环境变量 INIT_ADMIN_PASSWORD 覆盖。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private static final Set<String> WEAK_PASSWORDS = Set.of(
            "", "123456", "12345678", "admin", "password", "root", "sparrow",
            "CHANGE-ME-FIRST-LOGIN", "changeme", "changeme123"
    );

    private final AdminUserService adminUserService;
    private final InitProperties initProperties;

    @Override
    public void run(String... args) {
        warnIfWeakPassword();
        initAdminUser();
    }

    /**
     * 弱密码检测：为空或命中已知弱密码字典时打 WARN 提醒用户修改
     */
    private void warnIfWeakPassword() {
        String pwd = initProperties.getPassword();
        if (pwd == null || WEAK_PASSWORDS.contains(pwd.trim())) {
            log.warn("⚠️  检测到初始化管理员密码为空或弱密码（{}），请通过环境变量 INIT_ADMIN_PASSWORD 或配置项 sparrow.security.init.password 设置强密码后再启动生产环境！",
                    pwd == null ? "null" : pwd);
        }
    }

    /**
     * 初始化管理员账号
     */
    private void initAdminUser() {
        AdminUser existing = adminUserService.getByUsername(initProperties.getUsername());
        if (existing != null) {
            log.info("管理员账号已存在，跳过初始化: {}", initProperties.getUsername());
            return;
        }

        AdminUser admin = new AdminUser();
        admin.setUsername(initProperties.getUsername());
        admin.setPasswordHash(PasswordUtils.encode(initProperties.getPassword()));
        admin.setRole(initProperties.getRole());
        admin.setStatus(1);

        adminUserService.save(admin);
        log.info("初始化管理员账号成功: {} (角色: {})", initProperties.getUsername(), initProperties.getRole());
    }
}
