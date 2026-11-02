package com.sparrow.scheduler.admin.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sparrow.scheduler.admin.core.alarm.AlarmService;
import com.sparrow.scheduler.admin.entity.AlarmConfig;
import com.sparrow.scheduler.admin.entity.AlarmRecord;
import com.sparrow.scheduler.admin.enums.AlarmChannelEnum;
import com.sparrow.scheduler.admin.enums.AlarmScenarioEnum;
import com.sparrow.scheduler.admin.enums.AlarmStatusEnum;
import com.sparrow.scheduler.admin.mapper.AlarmConfigMapper;
import com.sparrow.scheduler.admin.mapper.AlarmRecordMapper;
import com.sparrow.scheduler.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 告警管理控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/alarm")
@RequiredArgsConstructor
@Tag(name = "告警管理", description = "告警配置、记录、测试接口")
public class AlarmController {

    private final AlarmService alarmService;
    private final AlarmConfigMapper alarmConfigMapper;
    private final AlarmRecordMapper alarmRecordMapper;

    // ==================== 告警配置管理 ====================

    @GetMapping("/configs")
    @Operation(summary = "分页获取告警配置列表")
    public Result<IPage<AlarmConfig>> getConfigs(
            @RequestParam(defaultValue = "1") Integer current,
            @RequestParam(defaultValue = "10") Integer size,
            @RequestParam(required = false) String scenario,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) String configName,
            @RequestParam(required = false) Integer enabled) {
        Page<AlarmConfig> page = new Page<>(current, size);
        LambdaQueryWrapper<AlarmConfig> wrapper = new LambdaQueryWrapper<>();
        if (scenario != null && !scenario.isEmpty()) {
            wrapper.eq(AlarmConfig::getScenario, scenario);
        }
        if (channel != null && !channel.isEmpty()) {
            wrapper.eq(AlarmConfig::getChannel, channel);
        }
        if (configName != null && !configName.isEmpty()) {
            wrapper.like(AlarmConfig::getConfigName, configName);
        }
        if (enabled != null) {
            wrapper.eq(AlarmConfig::getEnabled, enabled);
        }
        wrapper.orderByDesc(AlarmConfig::getCreateTime);
        IPage<AlarmConfig> result = alarmConfigMapper.selectPage(page, wrapper);
        return Result.success(result);
    }

    @PostMapping("/configs")
    @Operation(summary = "创建告警配置")
    public Result<AlarmConfig> createConfig(@RequestBody AlarmConfig config) {
        alarmService.createConfig(config);
        return Result.success(config);
    }

    @PutMapping("/configs")
    @Operation(summary = "更新告警配置")
    public Result<Void> updateConfig(@RequestBody AlarmConfig config) {
        alarmService.updateConfig(config);
        return Result.success();
    }

    @DeleteMapping("/configs/{configId}")
    @Operation(summary = "删除告警配置")
    public Result<Void> deleteConfig(@PathVariable Long configId) {
        alarmService.deleteConfig(configId);
        return Result.success();
    }

    @PostMapping("/configs/{configId}/toggle")
    @Operation(summary = "切换配置启用状态")
    public Result<Void> toggleConfig(@PathVariable Long configId) {
        alarmService.toggleConfigStatus(configId);
        return Result.success();
    }

    @PostMapping("/configs/test")
    @Operation(summary = "测试告警渠道")
    public Result<Map<String, Object>> testChannel(@RequestBody AlarmConfig config) {
        boolean success = alarmService.testChannel(config);
        Map<String, Object> result = new HashMap<>();
        result.put("success", success);
        result.put("message", success ? "测试消息发送成功" : "测试消息发送失败");
        return Result.success(result);
    }

    // ==================== 告警记录 ====================

    @GetMapping("/records")
    @Operation(summary = "分页获取告警记录")
    public Result<IPage<AlarmRecord>> getRecords(
            @RequestParam(defaultValue = "1") Integer current,
            @RequestParam(defaultValue = "10") Integer size,
            @RequestParam(required = false) String scenario,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) String level,
            @RequestParam(required = false) Integer status) {
        Page<AlarmRecord> page = new Page<>(current, size);
        LambdaQueryWrapper<AlarmRecord> wrapper = new LambdaQueryWrapper<>();
        if (scenario != null && !scenario.isEmpty()) {
            wrapper.eq(AlarmRecord::getScenario, scenario);
        }
        if (channel != null && !channel.isEmpty()) {
            wrapper.eq(AlarmRecord::getChannel, channel);
        }
        if (level != null && !level.isEmpty()) {
            wrapper.eq(AlarmRecord::getLevel, level);
        }
        if (status != null) {
            wrapper.eq(AlarmRecord::getStatus, status);
        }
        wrapper.orderByDesc(AlarmRecord::getCreateTime);
        IPage<AlarmRecord> result = alarmRecordMapper.selectPage(page, wrapper);
        return Result.success(result);
    }

    // ==================== 枚举选项 ====================

    @GetMapping("/enums")
    @Operation(summary = "获取告警相关枚举选项")
    public Result<Map<String, Object>> getEnums() {
        Map<String, Object> result = new HashMap<>();
        
        // 告警渠道
        result.put("channels", new Object[][]{
                {"DINGTALK", "钉钉机器人"},
                {"EMAIL", "邮件"}
        });
        
        // 告警场景
        result.put("scenarios", new Object[][]{
                {"TASK_FAILURE", "任务失败"},
                {"TASK_TIMEOUT", "任务超时"},
                {"EXECUTOR_OFFLINE", "执行器离线"},
                {"MAX_RETRY_EXHAUSTED", "重试耗尽"},
                {"DEAD_MESSAGE", "消息死信"},
                {"EXECUTOR_UNAVAILABLE", "执行器不可用"}
        });
        
        // 告警级别
        result.put("levels", new Object[][]{
                {"INFO", "信息"},
                {"WARN", "警告"},
                {"ERROR", "严重"}
        });
        
        // 目标类型
        result.put("targetTypes", new Object[][]{
                {"TASK", "按任务配置"},
                {"EXECUTOR_APP", "按应用配置"},
                {"GLOBAL", "全局配置"}
        });
        
        return Result.success(result);
    }

    // ==================== 手动触发告警 ====================

    @PostMapping("/trigger")
    @Operation(summary = "手动触发告警")
    public Result<Void> triggerAlarm(@RequestBody TriggerRequest request) {
        alarmService.triggerAlarm(
                AlarmScenarioEnum.getByCode(request.getScenario()),
                request.getTargetType(),
                request.getTargetId(),
                request.getTargetName(),
                request.getLevel(),
                request.getErrorMsg(),
                request.getDetailUrl()
        );
        return Result.success();
    }

    @PostMapping("/recovery")
    @Operation(summary = "发送恢复通知")
    public Result<Void> sendRecovery(@RequestBody RecoveryRequest request) {
        alarmService.sendRecoveryNotice(
                AlarmScenarioEnum.getByCode(request.getScenario()),
                request.getTargetType(),
                request.getTargetId(),
                request.getTargetName()
        );
        return Result.success();
    }

    // ==================== 内部DTO ====================

    @lombok.Data
    public static class TriggerRequest {
        private String scenario;
        private String targetType;
        private Long targetId;
        private String targetName;
        private String level;
        private String errorMsg;
        private String detailUrl;
    }

    @lombok.Data
    public static class RecoveryRequest {
        private String scenario;
        private String targetType;
        private Long targetId;
        private String targetName;
    }
}
