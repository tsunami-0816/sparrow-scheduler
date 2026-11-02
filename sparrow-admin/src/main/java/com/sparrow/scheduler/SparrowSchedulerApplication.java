package com.sparrow.scheduler;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@MapperScan({"com.sparrow.scheduler.mapper", "com.sparrow.scheduler.admin.mapper"})
@EnableScheduling
public class SparrowSchedulerApplication {

    public static void main(String[] args) {
        SpringApplication.run(SparrowSchedulerApplication.class, args);
    }
}
