package com.sparrow.scheduler.admin.controller;

import com.sparrow.scheduler.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 系统信息控制器
 * <p>
 * 返回真实运行环境信息，供「系统设置」页面展示，避免前端写死假数据。
 */
@RestController
@RequestMapping("/api/system")
@Tag(name = "系统信息", description = "运行时环境信息")
public class SystemController {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Value("${server.port:8080}")
    private int port;

    @Value("${spring.profiles.active:default}")
    private String profile;

    @Value("${spring.application.version:1.0.0}")
    private String version;

    @GetMapping("/info")
    @Operation(summary = "获取系统运行信息")
    public Result<Map<String, Object>> info() {
        RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();
        Runtime rt = Runtime.getRuntime();
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("systemName", "Sparrow Scheduler");
        info.put("version", version);
        info.put("profile", profile);
        info.put("port", port);
        info.put("javaVersion", System.getProperty("java.version"));
        info.put("jvmMaxMemoryMb", rt.maxMemory() / 1024 / 1024);
        info.put("cpuCores", rt.availableProcessors());
        info.put("startTime", LocalDateTime.ofInstant(
                Instant.ofEpochMilli(runtime.getStartTime()), ZoneId.systemDefault()).format(FMT));
        return Result.success(info);
    }
}
