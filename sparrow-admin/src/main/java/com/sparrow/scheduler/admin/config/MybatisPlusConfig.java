package com.sparrow.scheduler.admin.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.sparrow.scheduler.admin.context.NamespaceContext;
import net.sf.jsqlparser.expression.LongValue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Set;

@Configuration
public class MybatisPlusConfig {

    /**
     * 不加 Namespace 过滤的表（公共表/多租户元数据表）
     */
    private static final Set<String> IGNORE_NAMESPACE_TABLES = Set.of(
            "namespace",
            "idempotent_record",
            "delay_message_idempotent",
            "sys_user" // admin_user 用户表本身也做 namespace 过滤，但登录时查询可能不过滤，所以先忽略; 后续可按需开启
    );

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();

        // 1. Namespace 多租户拦截器（自动追加 WHERE namespace_id = ? / INSERT 赋值）
        //    注意：多租户拦截器要加在分页拦截器之前（MP 官方推荐顺序）
        TenantLineInnerInterceptor tenantLine = new TenantLineInnerInterceptor(new com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler() {
            @Override
            public net.sf.jsqlparser.expression.Expression getTenantId() {
                return new LongValue(NamespaceContext.get());
            }

            @Override
            public boolean ignoreTable(String tableName) {
                // 表名大小写兼容
                return tableName == null || IGNORE_NAMESPACE_TABLES.contains(tableName.toLowerCase());
            }

            @Override
            public String getTenantIdColumn() {
                return "namespace_id";
            }
        });
        interceptor.addInnerInterceptor(tenantLine);

        // 2. 分页拦截器
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        return interceptor;
    }
}
