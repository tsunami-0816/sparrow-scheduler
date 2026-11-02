package com.sparrow.scheduler.test;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 测试执行器启动类
 * <p>
 * 用于集群部署验证，提供 @SparrowJob 注解的测试任务。
 * 启动后自动向调度中心注册并上报心跳。
 *
 * @author Sparrow Scheduler Team
 */
@SpringBootApplication
public class TestExecutorApplication {

    public static void main(String[] args) {
        SpringApplication.run(TestExecutorApplication.class, args);
    }
}
