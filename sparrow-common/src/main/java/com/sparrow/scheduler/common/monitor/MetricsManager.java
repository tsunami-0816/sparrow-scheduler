package com.sparrow.scheduler.common.monitor;

import io.micrometer.core.instrument.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 统一指标管理类
 * <p>
 * 基于Micrometer的MeterRegistry封装所有业务指标，提供静态方法方便业务代码调用。
 * 所有指标自动带上application标签，由Micrometer配置全局生效。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Component
public class MetricsManager {

    private static MeterRegistry meterRegistry;

    // ==================== 指标名称常量 ====================

    public static final String SCHEDULER_TRIGGER_TOTAL = "sparrow_scheduler_trigger_total";
    public static final String SCHEDULER_EXECUTE_SECONDS = "sparrow_scheduler_execute_seconds";
    public static final String SCHEDULER_RUNNING_TASKS = "sparrow_scheduler_running_tasks";
    public static final String SCHEDULER_ERROR_MS = "sparrow_scheduler_error_ms";

    public static final String DELAY_DELIVER_TOTAL = "sparrow_delay_deliver_total";
    public static final String DELAY_TRIGGER_TOTAL = "sparrow_delay_trigger_total";
    public static final String DELAY_PENDING_MESSAGES = "sparrow_delay_pending_messages";
    public static final String DELAY_DEAD_MESSAGES = "sparrow_delay_dead_messages";
    public static final String DELAY_TRIGGER_ERROR_MS = "sparrow_delay_trigger_error_ms";

    public static final String EXECUTOR_APPS_TOTAL = "sparrow_executor_apps_total";
    public static final String EXECUTOR_ONLINE_NODES = "sparrow_executor_online_nodes";

    public static final String WHEEL_ADVANCE_TOTAL = "sparrow_wheel_advance_total";
    public static final String WHEEL_EMPTY_ADVANCE_TOTAL = "sparrow_wheel_empty_advance_total";
    public static final String WHEEL_TASK_DEGRADE_TOTAL = "sparrow_wheel_task_degrade_total";
    public static final String WHEEL_PENDING_TASKS = "sparrow_wheel_pending_tasks";

    public static final String ALARM_TOTAL = "sparrow_alarm_total";
    public static final String ALARM_SUCCESS_TOTAL = "sparrow_alarm_success_total";
    public static final String ALARM_FAILED_TOTAL = "sparrow_alarm_failed_total";
    public static final String ALARM_SUPPRESSED_TOTAL = "sparrow_alarm_suppressed_total";

    public MetricsManager(MeterRegistry registry) {
        meterRegistry = registry;
        log.info("MetricsManager initialized successfully");
    }

    public static MeterRegistry getMeterRegistry() {
        return meterRegistry;
    }

    // ==================== Counter操作 ====================

    public static void incrementCounter(String metricName, String... keyValues) {
        if (meterRegistry == null) return;
        try {
            Counter.builder(metricName)
                    .tags(keyValues)
                    .register(meterRegistry)
                    .increment();
        } catch (Exception e) {
            log.debug("Failed to increment counter: {}", metricName, e);
        }
    }

    public static void incrementCounterWithDesc(String metricName, String description, String... keyValues) {
        if (meterRegistry == null) return;
        try {
            Counter.builder(metricName)
                    .description(description)
                    .tags(keyValues)
                    .register(meterRegistry)
                    .increment();
        } catch (Exception e) {
            log.debug("Failed to increment counter: {}", metricName, e);
        }
    }

    public static void incrementCounterBy(String metricName, double amount, String... keyValues) {
        if (meterRegistry == null) return;
        try {
            Counter.builder(metricName)
                    .tags(keyValues)
                    .register(meterRegistry)
                    .increment(amount);
        } catch (Exception e) {
            log.debug("Failed to increment counter: {}", metricName, e);
        }
    }

    // ==================== Timer操作 ====================

    public static void recordTimer(String metricName, long duration, TimeUnit unit, String... keyValues) {
        if (meterRegistry == null) return;
        try {
            Timer.builder(metricName)
                    .tags(keyValues)
                    .register(meterRegistry)
                    .record(duration, unit);
        } catch (Exception e) {
            log.debug("Failed to record timer: {}", metricName, e);
        }
    }

    public static void recordTimerWithDesc(String metricName, String description, long duration, TimeUnit unit, String... keyValues) {
        if (meterRegistry == null) return;
        try {
            Timer.builder(metricName)
                    .description(description)
                    .tags(keyValues)
                    .register(meterRegistry)
                    .record(duration, unit);
        } catch (Exception e) {
            log.debug("Failed to record timer: {}", metricName, e);
        }
    }

    public static void recordTimerMillis(String metricName, long millis, String... keyValues) {
        recordTimer(metricName, millis, TimeUnit.MILLISECONDS, keyValues);
    }

    // ==================== Gauge操作 ====================

    public static void setGaugeValue(String metricName, AtomicLong value, String... keyValues) {
        if (meterRegistry == null) return;
        try {
            Gauge.builder(metricName, value, AtomicLong::get)
                    .tags(keyValues)
                    .register(meterRegistry);
        } catch (Exception e) {
            log.debug("Failed to set gauge: {}", metricName, e);
        }
    }

    public static void setGaugeValueWithDesc(String metricName, String description, AtomicLong value, String... keyValues) {
        if (meterRegistry == null) return;
        try {
            Gauge.builder(metricName, value, AtomicLong::get)
                    .description(description)
                    .tags(keyValues)
                    .register(meterRegistry);
        } catch (Exception e) {
            log.debug("Failed to set gauge: {}", metricName, e);
        }
    }

    // ==================== DistributionSummary操作 ====================

    public static void recordSummary(String metricName, double value, String... keyValues) {
        if (meterRegistry == null) return;
        try {
            DistributionSummary.builder(metricName)
                    .tags(keyValues)
                    .register(meterRegistry)
                    .record(value);
        } catch (Exception e) {
            log.debug("Failed to record summary: {}", metricName, e);
        }
    }

    public static void recordSummaryWithDesc(String metricName, String description, double value, String... keyValues) {
        if (meterRegistry == null) return;
        try {
            DistributionSummary.builder(metricName)
                    .description(description)
                    .tags(keyValues)
                    .register(meterRegistry)
                    .record(value);
        } catch (Exception e) {
            log.debug("Failed to record summary: {}", metricName, e);
        }
    }

    // ==================== 便捷方法 - 任务调度指标 ====================

    public static void recordTaskTrigger(String taskType, String status) {
        incrementCounter(SCHEDULER_TRIGGER_TOTAL, "task_type", taskType, "status", status);
    }

    public static void recordTaskExecution(String taskId, String executor, long durationMs) {
        recordTimerMillis(SCHEDULER_EXECUTE_SECONDS, durationMs, "task_id", taskId, "executor", executor);
    }

    public static void updateRunningTasks(int count) {
        if (meterRegistry == null) return;
        try {
            AtomicLong value = new AtomicLong(count);
            Gauge.builder(SCHEDULER_RUNNING_TASKS, value, AtomicLong::get)
                    .register(meterRegistry);
        } catch (Exception e) {
            log.debug("Failed to update running tasks gauge", e);
        }
    }

    public static void recordSchedulerError(double errorMs) {
        recordSummary(SCHEDULER_ERROR_MS, errorMs);
    }

    // ==================== 便捷方法 - 延时消息指标 ====================

    public static void recordMessageDeliver(String topic) {
        incrementCounter(DELAY_DELIVER_TOTAL, "topic", topic);
    }

    public static void recordMessageTrigger(String status) {
        incrementCounter(DELAY_TRIGGER_TOTAL, "status", status);
    }

    public static void updatePendingMessages(int count) {
        if (meterRegistry == null) return;
        try {
            AtomicLong value = new AtomicLong(count);
            Gauge.builder(DELAY_PENDING_MESSAGES, value, AtomicLong::get)
                    .register(meterRegistry);
        } catch (Exception e) {
            log.debug("Failed to update pending messages gauge", e);
        }
    }

    public static void updateDeadMessages(int count) {
        if (meterRegistry == null) return;
        try {
            AtomicLong value = new AtomicLong(count);
            Gauge.builder(DELAY_DEAD_MESSAGES, value, AtomicLong::get)
                    .register(meterRegistry);
        } catch (Exception e) {
            log.debug("Failed to update dead messages gauge", e);
        }
    }

    public static void recordMessageTriggerError(double errorMs) {
        recordSummary(DELAY_TRIGGER_ERROR_MS, errorMs);
    }

    // ==================== 便捷方法 - 执行器指标 ====================

    public static void updateExecutorAppsTotal(int count) {
        if (meterRegistry == null) return;
        try {
            AtomicLong value = new AtomicLong(count);
            Gauge.builder(EXECUTOR_APPS_TOTAL, value, AtomicLong::get)
                    .register(meterRegistry);
        } catch (Exception e) {
            log.debug("Failed to update executor apps gauge", e);
        }
    }

    public static void updateOnlineNodes(String appId, int count) {
        if (meterRegistry == null) return;
        try {
            AtomicLong value = new AtomicLong(count);
            Gauge.builder(EXECUTOR_ONLINE_NODES, value, AtomicLong::get)
                    .tags("app_id", appId)
                    .register(meterRegistry);
        } catch (Exception e) {
            log.debug("Failed to update online nodes gauge", e);
        }
    }

    // ==================== 便捷方法 - 时间轮指标 ====================

    public static void recordWheelAdvance(String wheelName) {
        incrementCounter(WHEEL_ADVANCE_TOTAL, "wheel", wheelName);
    }

    public static void recordWheelEmptyAdvance(String wheelName) {
        incrementCounter(WHEEL_EMPTY_ADVANCE_TOTAL, "wheel", wheelName);
    }

    public static void recordTaskDegrade(String fromWheel, String toWheel) {
        incrementCounter(WHEEL_TASK_DEGRADE_TOTAL, "from_wheel", fromWheel, "to_wheel", toWheel);
    }

    public static void updateWheelPendingTasks(int count) {
        if (meterRegistry == null) return;
        try {
            AtomicLong value = new AtomicLong(count);
            Gauge.builder(WHEEL_PENDING_TASKS, value, AtomicLong::get)
                    .register(meterRegistry);
        } catch (Exception e) {
            log.debug("Failed to update wheel pending tasks gauge", e);
        }
    }

    public static void recordWheelTaskAdd(String wheelName) {
        incrementCounter(DELAY_DELIVER_TOTAL, "topic", "wheel_" + wheelName);
    }

    public static void recordWheelTaskTrigger(String status) {
        incrementCounter(DELAY_TRIGGER_TOTAL, "status", status);
    }

    public static void recordWheelTriggerError(double errorMs) {
        recordSummary(DELAY_TRIGGER_ERROR_MS, errorMs);
    }

    // ==================== 便捷方法 - 告警指标 ====================

    public static void recordAlarm(String channel, String status) {
        incrementCounter(ALARM_TOTAL, "channel", channel, "status", status);
        switch (status) {
            case "success":
                incrementCounter(ALARM_SUCCESS_TOTAL, "channel", channel);
                break;
            case "send_failed":
            case "exception":
            case "config_error":
                incrementCounter(ALARM_FAILED_TOTAL, "channel", channel);
                break;
            case "suppressed":
                incrementCounter(ALARM_SUPPRESSED_TOTAL, "channel", channel);
                break;
            default:
                break;
        }
    }
}