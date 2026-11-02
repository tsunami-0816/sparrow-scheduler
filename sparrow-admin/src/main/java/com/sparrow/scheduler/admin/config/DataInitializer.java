package com.sparrow.scheduler.admin.config;

import com.sparrow.scheduler.admin.entity.AdminUser;
import com.sparrow.scheduler.admin.security.InitProperties;
import com.sparrow.scheduler.admin.security.PasswordUtils;
import com.sparrow.scheduler.admin.service.AdminUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/**
 * 数据初始化器
 * <p>
 * 应用启动时自动检查并初始化管理员账号。
 * 默认账号: admin / 123456
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final AdminUserService adminUserService;
    private final InitProperties initProperties;

    @Override
    public void run(String... args) {
        initAdminUser();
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
