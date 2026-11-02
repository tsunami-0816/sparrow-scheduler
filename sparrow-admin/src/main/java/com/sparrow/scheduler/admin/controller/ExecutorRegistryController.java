package com.sparrow.scheduler.admin.controller;

import com.sparrow.scheduler.admin.dto.ExecutorHeartbeatDTO;
import com.sparrow.scheduler.admin.dto.ExecutorRegisterDTO;
import com.sparrow.scheduler.admin.dto.ExecutorUnregisterDTO;
import com.sparrow.scheduler.admin.service.ExecutorRegistryService;
import com.sparrow.scheduler.common.result.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * 执行器注册管理Controller
 */
@Slf4j
@RestController
@RequestMapping("/registry")
@RequiredArgsConstructor
public class ExecutorRegistryController {

    private final ExecutorRegistryService registryService;

    /**
     * 执行器注册
     */
    @PostMapping("/register")
    public Result<Long> register(@Validated @RequestBody ExecutorRegisterDTO dto) {
        Long nodeId = registryService.register(dto);
        return Result.success(nodeId);
    }

    /**
     * 心跳上报
     */
    @PostMapping("/heartbeat")
    public Result<Boolean> heartbeat(@Validated @RequestBody ExecutorHeartbeatDTO dto) {
        boolean success = registryService.heartbeat(dto);
        return Result.success(success);
    }

    /**
     * 执行器注销
     */
    @PostMapping("/unregister")
    public Result<Boolean> unregister(@Validated @RequestBody ExecutorUnregisterDTO dto) {
        boolean success = registryService.unregister(dto);
        return Result.success(success);
    }
}