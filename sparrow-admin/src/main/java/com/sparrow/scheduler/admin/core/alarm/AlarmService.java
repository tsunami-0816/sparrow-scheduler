package com.sparrow.scheduler.admin.core.alarm;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sparrow.scheduler.admin.entity.AlarmConfig;
import com.sparrow.scheduler.admin.entity.AlarmRecord;
import com.sparrow.scheduler.admin.enums.AlarmChannelEnum;
import com.sparrow.scheduler.admin.enums.AlarmScenarioEnum;
import com.sparrow.scheduler.admin.enums.AlarmStatusEnum;
import com.sparrow.scheduler.admin.mapper.AlarmConfigMapper;
import com.sparrow.scheduler.admin.mapper.AlarmRecordMapper;
import com.sparrow.scheduler.common.monitor.MetricsManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * 告警服务
 * <p>
 * 负责告警的触发、抑制、恢复等全生命周期管理。
 * 支持钉钉机器人、邮件两种渠道。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlarmService {

    private final AlarmConfigMapper configMapper;
    private final AlarmRecordMapper recordMapper;
    private final List<AlarmChannel> channels;

    @Autowired(required = false)
    private StringRedisTemplate redisTemplate;

    /**
     * 告警抑制缓存：key -> 上次发送时间
     * 使用本地缓存作为Redis降级方案
     */
    private final Map<String, Long> alarmSuppressCache = new ConcurrentHashMap<>();

    /**
     * 故障状态缓存：key -> 是否处于故障状态
     * 用于实现恢复通知
     */
    private final Map<String, Boolean> faultStatusCache = new ConcurrentHashMap<>();

    /**
     * 触发告警
     *
     * @param scenario   告警场景
     * @param targetType 目标类型：TASK/EXECUTOR_APP/GLOBAL
     * @param targetId   目标ID
     * @param targetName 目标名称
     * @param level      告警级别：INFO/WARN/ERROR
     * @param errorMsg   异常信息
     * @param detailUrl  详情链接
     */
    public void triggerAlarm(AlarmScenarioEnum scenario, String targetType, Long targetId,
                              String targetName, String level, String errorMsg, String detailUrl) {
        // 1. 查询匹配的告警配置
        List<AlarmConfig> configs = findAlarmConfigs(scenario, targetType, targetId);
        
        if (configs.isEmpty()) {
            log.debug("[告警] 无匹配的告警配置: scenario={}, targetType={}, targetId={}",
                    scenario, targetType, targetId);
            return;
        }

        // 2. 构建告警消息
        AlarmMessage message = AlarmMessage.builder()
                .title(getAlarmTitle(scenario, targetName))
                .content(buildAlarmContent(scenario, targetName, errorMsg, detailUrl))
                .level(level)
                .scenario(scenario.getCode())
                .targetType(targetType)
                .targetId(targetId)
                .targetName(targetName)
                .errorMsg(errorMsg)
                .detailUrl(detailUrl)
                .build();

        // 3. 异步发送告警
        for (AlarmConfig config : configs) {
            sendAlarmAsync(config, message);
        }

        // 4. 记录指标
        MetricsManager.recordAlarm("trigger", scenario.getCode());
    }

    /**
     * 故障恢复通知
     *
     * @param scenario   告警场景
     * @param targetType 目标类型
     * @param targetId   目标ID
     * @param targetName 目标名称
     */
    public void sendRecoveryNotice(AlarmScenarioEnum scenario, String targetType, Long targetId,
                                    String targetName) {
        String suppressKey = buildSuppressKey(scenario.getCode(), targetType, targetId);
        
        // 检查是否有故障状态
        if (!faultStatusCache.containsKey(suppressKey)) {
            return;
        }

        // 移除故障状态
        faultStatusCache.remove(suppressKey);

        // 查询配置并发送恢复通知
        List<AlarmConfig> configs = findAlarmConfigs(scenario, targetType, targetId);
        
        AlarmMessage recoveryMessage = AlarmMessage.builder()
                .title("✅ 故障恢复通知")
                .content(String.format("【%s】%s 已恢复正常运行。", 
                        scenario.getDesc(), targetName))
                .level("INFO")
                .scenario(scenario.getCode())
                .targetType(targetType)
                .targetId(targetId)
                .targetName(targetName)
                .errorMsg(null)
                .build();

        for (AlarmConfig config : configs) {
            sendAlarmAsync(config, recoveryMessage);
        }

        log.info("[告警] 发送恢复通知: scenario={}, targetType={}, targetId={}",
                scenario, targetType, targetId);
    }

    /**
     * 异步发送告警
     */
    @Async("taskExecutor")
    public void sendAlarmAsync(AlarmConfig config, AlarmMessage message) {
        try {
            // 1. 检查告警抑制
            if (isSuppressed(config, message)) {
                log.debug("[告警] 已被抑制: configId={}, scenario={}, targetId={}",
                        config.getConfigId(), message.getScenario(), message.getTargetId());
                MetricsManager.recordAlarm("suppressed", message.getScenario());
                return;
            }

            // 2. 获取对应渠道
            AlarmChannel channel = getChannel(config.getChannel());
            if (channel == null) {
                log.error("[告警] 渠道未实现: channel={}", config.getChannel());
                MetricsManager.recordAlarm("channel_not_found", config.getChannel());
                return;
            }

            // 3. 发送告警
            boolean success = channel.send(config, message);

            // 4. 记录告警记录
            saveAlarmRecord(config, message, success, null);

            if (success) {
                // 5. 记录抑制时间
                recordSuppressTime(config, message);
                // 6. 标记故障状态
                faultStatusCache.put(
                        buildSuppressKey(message.getScenario(), message.getTargetType(), message.getTargetId()),
                        true);
                log.info("[告警] 发送成功: configId={}, channel={}, scenario={}, targetId={}",
                        config.getConfigId(), config.getChannel(), message.getScenario(), message.getTargetId());
            } else {
                log.warn("[告警] 发送失败: configId={}, channel={}", config.getConfigId(), config.getChannel());
            }

        } catch (Exception e) {
            log.error("[告警] 发送异常: configId={}, scenario={}", config.getConfigId(), message.getScenario(), e);
            saveAlarmRecord(config, message, false, e.getMessage());
        }
    }

    /**
     * 检查是否被抑制
     */
    private boolean isSuppressed(AlarmConfig config, AlarmMessage message) {
        int silencePeriod = config.getSilencePeriod() != null ? config.getSilencePeriod() : 300; // 默认5分钟
        
        String suppressKey = buildSuppressKey(message.getScenario(), message.getTargetType(), message.getTargetId());

        // 先尝试Redis
        if (redisTemplate != null) {
            try {
                String lastTimeStr = redisTemplate.opsForValue().get(suppressKey);
                if (lastTimeStr != null) {
                    long lastTime = Long.parseLong(lastTimeStr);
                    long elapsed = System.currentTimeMillis() - lastTime;
                    if (elapsed < silencePeriod * 1000L) {
                        return true;
                    }
                }
                return false;
            } catch (Exception e) {
                log.warn("[告警抑制] Redis异常，降级到本地缓存", e);
            }
        }

        // 本地缓存降级
        Long lastTime = alarmSuppressCache.get(suppressKey);
        if (lastTime != null) {
            long elapsed = System.currentTimeMillis() - lastTime;
            return elapsed < silencePeriod * 1000L;
        }
        return false;
    }

    /**
     * 记录抑制时间
     */
    private void recordSuppressTime(AlarmConfig config, AlarmMessage message) {
        String suppressKey = buildSuppressKey(message.getScenario(), message.getTargetType(), message.getTargetId());
        long now = System.currentTimeMillis();

        // Redis
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().set(
                        suppressKey,
                        String.valueOf(now),
                        Duration.ofSeconds(config.getSilencePeriod() != null ? config.getSilencePeriod() : 300)
                );
            } catch (Exception e) {
                log.warn("[告警抑制] Redis记录异常，降级到本地缓存", e);
            }
        }

        // 本地缓存
        alarmSuppressCache.put(suppressKey, now);
    }

    /**
     * 构建抑制Key
     */
    private String buildSuppressKey(String scenario, String targetType, Long targetId) {
        return "alarm:suppress:" + scenario + ":" + targetType + ":" + targetId;
    }

    /**
     * 查找匹配的告警配置
     */
    private List<AlarmConfig> findAlarmConfigs(AlarmScenarioEnum scenario, String targetType, Long targetId) {
        LambdaQueryWrapper<AlarmConfig> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AlarmConfig::getEnabled, 1)
               .eq(AlarmConfig::getScenario, scenario.getCode())
               .orderByDesc(AlarmConfig::getCreateTime);

        // 优先级：任务/应用级别 > 全局级别
        if (targetId != null) {
            // 先查任务/应用级配置
            wrapper.eq(AlarmConfig::getTargetType, targetType)
                   .eq(AlarmConfig::getTargetId, targetId)
                   .or()
                   .eq(AlarmConfig::getTargetType, "GLOBAL")
                   .eq(AlarmConfig::getTargetId, 0L);
        } else {
            wrapper.eq(AlarmConfig::getTargetType, "GLOBAL");
        }

        return configMapper.selectList(wrapper);
    }

    /**
     * 获取渠道实现
     */
    private AlarmChannel getChannel(String channelType) {
        if (channelType == null) {
            return null;
        }
        for (AlarmChannel channel : channels) {
            if (channel.getChannelType().equals(channelType)) {
                return channel;
            }
        }
        return null;
    }

    /**
     * 保存告警记录
     */
    private void saveAlarmRecord(AlarmConfig config, AlarmMessage message, boolean success, String errorMsg) {
        AlarmRecord record = new AlarmRecord();
        record.setConfigId(config.getConfigId());
        record.setChannel(config.getChannel());
        record.setScenario(message.getScenario());
        record.setTargetType(message.getTargetType());
        record.setTargetId(message.getTargetId());
        record.setTitle(message.getTitle());
        record.setContent(message.getContent());
        record.setLevel(message.getLevel());
        record.setStatus(success ? AlarmStatusEnum.SENT.getCode() : AlarmStatusEnum.FAILED.getCode());
        record.setErrorMsg(errorMsg);

        recordMapper.insert(record);
    }

    private String getAlarmTitle(AlarmScenarioEnum scenario, String targetName) {
        return String.format("【%s】%s", scenario.getDesc(), targetName);
    }

    private String buildAlarmContent(AlarmScenarioEnum scenario, String targetName, 
                                      String errorMsg, String detailUrl) {
        StringBuilder content = new StringBuilder();
        content.append("告警类型：").append(scenario.getDesc()).append("\n");
        content.append("目标：").append(targetName).append("\n");
        content.append("时间：").append(LocalDateTime.now()).append("\n");
        if (errorMsg != null) {
            content.append("异常信息：").append(errorMsg).append("\n");
        }
        if (detailUrl != null) {
            content.append("详情链接：").append(detailUrl);
        }
        return content.toString();
    }

    // ==================== 配置管理方法 ====================

    /**
     * 获取所有告警配置
     */
    public List<AlarmConfig> getAllConfigs() {
        return configMapper.selectList(null);
    }

    /**
     * 分页获取告警配置
     */
    public List<AlarmConfig> getConfigsPage(int page, int size, String scenario, String channel) {
        LambdaQueryWrapper<AlarmConfig> wrapper = new LambdaQueryWrapper<>();
        if (scenario != null && !scenario.isEmpty()) {
            wrapper.eq(AlarmConfig::getScenario, scenario);
        }
        if (channel != null && !channel.isEmpty()) {
            wrapper.eq(AlarmConfig::getChannel, channel);
        }
        wrapper.orderByDesc(AlarmConfig::getCreateTime);
        wrapper.last("LIMIT " + (page - 1) * size + "," + size);
        return configMapper.selectList(wrapper);
    }

    /**
     * 创建告警配置
     */
    public void createConfig(AlarmConfig config) {
        configMapper.insert(config);
    }

    /**
     * 更新告警配置
     */
    public void updateConfig(AlarmConfig config) {
        configMapper.updateById(config);
    }

    /**
     * 删除告警配置
     */
    public void deleteConfig(Long configId) {
        configMapper.deleteById(configId);
    }

    /**
     * 切换配置状态
     */
    public void toggleConfigStatus(Long configId) {
        AlarmConfig config = configMapper.selectById(configId);
        if (config != null) {
            config.setEnabled(config.getEnabled() == 1 ? 0 : 1);
            configMapper.updateById(config);
        }
    }

    /**
     * 测试告警渠道
     */
    public boolean testChannel(AlarmConfig config) {
        AlarmMessage testMessage = AlarmMessage.builder()
                .title("🔔 告警渠道测试")
                .content("这是一条测试告警消息，用于验证告警渠道是否正常工作。")
                .level("INFO")
                .scenario("TEST")
                .targetType("GLOBAL")
                .targetId(0L)
                .targetName("测试")
                .build();

        AlarmChannel channel = getChannel(config.getChannel());
        if (channel == null) {
            return false;
        }

        return channel.send(config, testMessage);
    }

    /**
     * 获取告警记录
     */
    public List<AlarmRecord> getAlarmRecords(int page, int size, String scenario, String channel) {
        LambdaQueryWrapper<AlarmRecord> wrapper = new LambdaQueryWrapper<>();
        if (scenario != null && !scenario.isEmpty()) {
            wrapper.eq(AlarmRecord::getScenario, scenario);
        }
        if (channel != null && !channel.isEmpty()) {
            wrapper.eq(AlarmRecord::getChannel, channel);
        }
        wrapper.orderByDesc(AlarmRecord::getCreateTime);
        wrapper.last("LIMIT " + (page - 1) * size + "," + size);
        return recordMapper.selectList(wrapper);
    }
}
