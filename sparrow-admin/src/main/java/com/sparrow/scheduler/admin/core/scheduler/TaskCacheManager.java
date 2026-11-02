package com.sparrow.scheduler.admin.core.scheduler;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.sparrow.scheduler.admin.entity.SchedulerTask;
import com.sparrow.scheduler.admin.mapper.SchedulerTaskMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 任务缓存管理器
 * <p>
 * 优化点：基于 Caffeine 的本地热点任务缓存
 * <ul>
 *   <li>缓存 taskId -> SchedulerTask 映射，减少数据库查询</li>
 *   <li>TTL 5 分钟，最大容量 10000 条</li>
 *   <li>任务更新/删除时主动失效缓存</li>
 *   <li>支持统计命中率（通过 Caffeine recordStats）</li>
 * </ul>
 *
 * @author Sparrow Scheduler Team
 * @version 2.0.0
 */
@Slf4j
@Component
public class TaskCacheManager {

    /**
     * 缓存最大容量
     */
    private static final int MAX_CACHE_SIZE = 10_000;

    /**
     * 缓存过期时间（分钟）
     */
    private static final int CACHE_EXPIRE_MINUTES = 5;

    private final SchedulerTaskMapper taskMapper;

    /**
     * Caffeine 缓存实例
     */
    private final Cache<Long, SchedulerTask> taskCache;

    public TaskCacheManager(SchedulerTaskMapper taskMapper) {
        this.taskMapper = taskMapper;
        this.taskCache = Caffeine.newBuilder()
                .maximumSize(MAX_CACHE_SIZE)
                .expireAfterWrite(CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES)
                .recordStats()
                .build();
        log.info("TaskCacheManager initialized, maxSize={}, expireMinutes={}", MAX_CACHE_SIZE, CACHE_EXPIRE_MINUTES);
    }

    /**
     * 根据 taskId 获取任务（先查缓存，再查数据库）
     *
     * @param taskId 任务ID
     * @return 任务对象，未找到返回 null
     */
    public SchedulerTask getTaskById(Long taskId) {
        if (taskId == null) {
            return null;
        }
        SchedulerTask task = taskCache.getIfPresent(taskId);
        if (task != null) {
            log.debug("Task cache hit: taskId={}", taskId);
            return task;
        }
        // 缓存未命中，查询数据库
        task = taskMapper.selectById(taskId);
        if (task != null) {
            taskCache.put(taskId, task);
            log.debug("Task cache miss, loaded from DB: taskId={}", taskId);
        }
        return task;
    }

    /**
     * 将任务放入缓存（用于批量加载时预热）
     *
     * @param task 任务对象
     */
    public void putTask(SchedulerTask task) {
        if (task != null && task.getTaskId() != null) {
            taskCache.put(task.getTaskId(), task);
        }
    }

    /**
     * 批量预热缓存
     *
     * @param tasks 任务列表
     */
    public void putAll(java.util.List<SchedulerTask> tasks) {
        if (tasks == null || tasks.isEmpty()) {
            return;
        }
        for (SchedulerTask task : tasks) {
            putTask(task);
        }
        log.debug("Preheated cache with {} tasks", tasks.size());
    }

    /**
     * 失效缓存（任务更新或删除时调用）
     *
     * @param taskId 任务ID
     */
    public void invalidate(Long taskId) {
        if (taskId != null) {
            taskCache.invalidate(taskId);
            log.debug("Task cache invalidated: taskId={}", taskId);
        }
    }

    /**
     * 清空所有缓存
     */
    public void invalidateAll() {
        taskCache.invalidateAll();
        log.info("Task cache cleared");
    }

    /**
     * 获取缓存统计信息
     */
    public String getStats() {
        com.github.benmanes.caffeine.cache.stats.CacheStats stats = taskCache.stats();
        return String.format("TaskCache{size=%d, hitCount=%d, missCount=%d, hitRate=%.2f%%, evictionCount=%d}",
                taskCache.estimatedSize(),
                stats.hitCount(),
                stats.missCount(),
                stats.hitRate() * 100,
                stats.evictionCount());
    }
}
