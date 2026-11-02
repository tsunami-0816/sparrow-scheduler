package com.sparrow.scheduler.common.util;

import lombok.extern.slf4j.Slf4j;
import org.quartz.CronExpression;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Cron表达式工具类
 * <p>
 * 基于Quartz的CronExpression封装，提供Cron表达式校验和执行时间计算功能。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
public class CronUtil {

    private CronUtil() {
        throw new UnsupportedOperationException("Utility class cannot be instantiated");
    }

    /**
     * 校验Cron表达式合法性
     *
     * @param cronExpression Cron表达式
     * @return 是否合法
     */
    public static boolean isValid(String cronExpression) {
        if (cronExpression == null || cronExpression.trim().isEmpty()) {
            return false;
        }
        try {
            CronExpression.validateExpression(cronExpression);
            return true;
        } catch (ParseException e) {
            log.debug("Invalid cron expression: {}", cronExpression, e);
            return false;
        }
    }

    /**
     * 获取Cron表达式的下一次执行时间
     *
     * @param cronExpression Cron表达式
     * @return 下一次执行时间，如果表达式无效则返回null
     */
    public static Date getNextTime(String cronExpression) {
        if (!isValid(cronExpression)) {
            log.warn("Invalid cron expression: {}", cronExpression);
            return null;
        }
        try {
            CronExpression cron = new CronExpression(cronExpression);
            return cron.getNextValidTimeAfter(new Date());
        } catch (ParseException e) {
            log.error("Failed to parse cron expression: {}", cronExpression, e);
            return null;
        }
    }

    /**
     * 获取Cron表达式从指定时间开始的下一次执行时间
     *
     * @param cronExpression Cron表达式
     * @param fromTime       起始时间
     * @return 下一次执行时间
     */
    public static Date getNextTime(String cronExpression, Date fromTime) {
        if (!isValid(cronExpression)) {
            log.warn("Invalid cron expression: {}", cronExpression);
            return null;
        }
        try {
            CronExpression cron = new CronExpression(cronExpression);
            return cron.getNextValidTimeAfter(fromTime);
        } catch (ParseException e) {
            log.error("Failed to parse cron expression: {}", cronExpression, e);
            return null;
        }
    }

    /**
     * 计算未来N次执行时间
     *
     * @param cronExpression Cron表达式
     * @param count          执行次数
     * @return 执行时间列表
     */
    public static List<Date> getNextTimes(String cronExpression, int count) {
        return getNextTimes(cronExpression, new Date(), count);
    }

    /**
     * 计算从指定时间开始未来N次执行时间
     *
     * @param cronExpression Cron表达式
     * @param fromTime       起始时间
     * @param count          执行次数
     * @return 执行时间列表
     */
    public static List<Date> getNextTimes(String cronExpression, Date fromTime, int count) {
        List<Date> times = new ArrayList<>();
        if (!isValid(cronExpression)) {
            log.warn("Invalid cron expression: {}", cronExpression);
            return times;
        }
        if (count <= 0) {
            return times;
        }
        try {
            CronExpression cron = new CronExpression(cronExpression);
            Date nextTime = cron.getNextValidTimeAfter(fromTime);
            int generated = 0;
            // 防止无限循环，最多生成count*10次
            int maxIterations = count * 10;
            int iterations = 0;

            while (nextTime != null && generated < count && iterations < maxIterations) {
                times.add(nextTime);
                generated++;
                iterations++;
                nextTime = cron.getNextValidTimeAfter(nextTime);
            }
        } catch (ParseException e) {
            log.error("Failed to parse cron expression: {}", cronExpression, e);
        }
        return times;
    }

    /**
     * 获取Cron表达式的描述信息（人类可读）
     *
     * @param cronExpression Cron表达式
     * @return 描述信息
     */
    public static String getDescription(String cronExpression) {
        if (!isValid(cronExpression)) {
            return "无效的Cron表达式";
        }
        try {
            CronExpression cron = new CronExpression(cronExpression);
            return cron.getExpressionSummary();
        } catch (ParseException e) {
            return "无法解析的Cron表达式";
        }
    }

    /**
     * 计算两个时间之间的执行次数
     *
     * @param cronExpression Cron表达式
     * @param startTime      开始时间
     * @param endTime        结束时间
     * @return 执行次数
     */
    public static int countBetween(String cronExpression, Date startTime, Date endTime) {
        if (!isValid(cronExpression)) {
            return 0;
        }
        if (startTime == null || endTime == null || startTime.after(endTime)) {
            return 0;
        }
        int count = 0;
        try {
            CronExpression cron = new CronExpression(cronExpression);
            Date nextTime = cron.getNextValidTimeAfter(startTime);
            int maxIterations = 10000;
            int iterations = 0;

            while (nextTime != null && !nextTime.after(endTime) && iterations < maxIterations) {
                count++;
                iterations++;
                nextTime = cron.getNextValidTimeAfter(nextTime);
            }
        } catch (ParseException e) {
            log.error("Failed to count executions between times", e);
        }
        return count;
    }

    /**
     * 验证并创建CronExpression对象
     *
     * @param cronExpression Cron表达式
     * @return CronExpression对象，如果无效则返回null
     */
    public static CronExpression createCronExpression(String cronExpression) {
        if (!isValid(cronExpression)) {
            return null;
        }
        try {
            return new CronExpression(cronExpression);
        } catch (ParseException e) {
            return null;
        }
    }
}
