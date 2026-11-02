package com.sparrow.scheduler.admin.core.alarm;

import com.sparrow.scheduler.admin.entity.AlarmConfig;

/**
 * 告警渠道接口
 */
public interface AlarmChannel {

    /**
     * 获取渠道类型
     */
    String getChannelType();

    /**
     * 发送告警
     *
     * @param config 告警配置
     * @param message 告警消息
     * @return 发送结果
     */
    boolean send(AlarmConfig config, AlarmMessage message);
}
