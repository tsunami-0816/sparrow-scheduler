package com.sparrow.scheduler.sdk.registry;

import com.sparrow.scheduler.sdk.config.SparrowJobInfo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 任务注册中心
 * <p>
 * 存储和管理所有已注册的任务处理器
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
@Component
public class JobRegistry {

    /**
     * 任务注册表：任务名称 -> 任务信息
     */
    private final Map<String, SparrowJobInfo> jobMap = new ConcurrentHashMap<>();

    /**
     * 注册任务
     */
    public void register(SparrowJobInfo jobInfo) {
        String name = jobInfo.getName();
        if (jobMap.containsKey(name)) {
            log.warn("[任务注册] 任务名称已存在，将覆盖: name={}", name);
        }
        jobMap.put(name, jobInfo);
        log.debug("[任务注册] 注册成功: name={}, group={}", name, jobInfo.getGroup());
    }

    /**
     * 注销任务
     */
    public void unregister(String name) {
        SparrowJobInfo removed = jobMap.remove(name);
        if (removed != null) {
            log.info("[任务注册] 注销成功: name={}", name);
        }
    }

    /**
     * 获取任务
     */
    public SparrowJobInfo getJob(String name) {
        return jobMap.get(name);
    }

    /**
     * 检查任务是否存在
     */
    public boolean contains(String name) {
        return jobMap.containsKey(name);
    }

    /**
     * 获取所有任务
     */
    public Map<String, SparrowJobInfo> getAllJobs() {
        return new ConcurrentHashMap<>(jobMap);
    }

    /**
     * 获取已启用的任务
     */
    public Map<String, SparrowJobInfo> getEnabledJobs() {
        Map<String, SparrowJobInfo> result = new ConcurrentHashMap<>();
        for (Map.Entry<String, SparrowJobInfo> entry : jobMap.entrySet()) {
            if (entry.getValue().isEnabled()) {
                result.put(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }

    /**
     * 获取任务数量
     */
    public int size() {
        return jobMap.size();
    }

    /**
     * 清空所有任务
     */
    public void clear() {
        jobMap.clear();
        log.info("[任务注册] 已清空所有任务");
    }
}
