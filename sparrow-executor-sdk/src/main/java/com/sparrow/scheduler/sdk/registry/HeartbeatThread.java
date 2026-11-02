package com.sparrow.scheduler.sdk.registry;

import com.sparrow.scheduler.sdk.config.SchedulerExecutorProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 心跳上报线程
 * 定时向调度中心发送心跳
 */
@Slf4j
@RequiredArgsConstructor
public class HeartbeatThread implements Runnable {

    private final ExecutorRegistry registry;
    private final SchedulerExecutorProperties properties;

    // 运行状态
    private volatile boolean running = true;

    // 心跳失败次数
    private int failCount = 0;

    // 最大失败次数
    private static final int MAX_FAIL_COUNT = 3;

    @Override
    public void run() {
        log.info("[心跳线程] 启动，心跳间隔: {}ms", properties.getHeartbeatInterval());

        while (running) {
            try {
                // 发送心跳
                boolean success = registry.heartbeat();

                if (success) {
                    failCount = 0;
                } else {
                    failCount++;
                    if (failCount >= MAX_FAIL_COUNT) {
                        log.warn("[心跳线程] 连续{}次心跳失败，将尝试重新注册", failCount);
                        // 尝试重新注册
                        registry.register();
                        failCount = 0;
                    }
                }

                // 等待下一次心跳
                Thread.sleep(properties.getHeartbeatInterval());
            } catch (InterruptedException e) {
                log.info("[心跳线程] 被中断");
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.error("[心跳线程] 异常", e);
            }
        }

        log.info("[心跳线程] 已停止");
    }

    /**
     * 停止心跳线程
     */
    public void stop() {
        log.info("[心跳线程] 正在停止...");
        running = false;
    }
}