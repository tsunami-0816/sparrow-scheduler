package com.sparrow.scheduler.sdk.config;

import lombok.extern.slf4j.Slf4j;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
public class TaskRegistry {

    private final SchedulerExecutorProperties properties;

    private final Map<String, TaskInfo> taskMap = new ConcurrentHashMap<>();

    public TaskRegistry(SchedulerExecutorProperties properties) {
        this.properties = properties;
    }

    public void register(TaskInfo taskInfo) {
        taskMap.put(taskInfo.getTaskId(), taskInfo);
    }

    public void unregister(String taskId) {
        taskMap.remove(taskId);
    }

    public TaskInfo getTask(String taskId) {
        return taskMap.get(taskId);
    }

    public Map<String, TaskInfo> getAllTasks() {
        return new ConcurrentHashMap<>(taskMap);
    }

    public boolean containsTask(String taskId) {
        return taskMap.containsKey(taskId);
    }

    public SchedulerExecutorProperties getProperties() {
        return properties;
    }

    public void execute(String taskId, String param) {
        TaskInfo taskInfo = taskMap.get(taskId);
        if (taskInfo == null) {
            throw new IllegalArgumentException("任务不存在: " + taskId);
        }
        if (!taskInfo.isEnabled()) {
            throw new IllegalStateException("任务已禁用: " + taskId);
        }

        try {
            log.info("执行任务: {}, 参数: {}", taskId, param);
            Object bean = getBean(taskInfo);
            Method method = taskInfo.getMethod();
            method.setAccessible(true);
            
            if (method.getParameterCount() == 0) {
                method.invoke(bean);
            } else if (method.getParameterCount() == 1) {
                method.invoke(bean, param);
            } else {
                throw new UnsupportedOperationException("任务方法只支持0或1个参数");
            }
        } catch (Exception e) {
            log.error("任务执行失败: {}", taskId, e);
            throw new RuntimeException("任务执行失败: " + taskId, e);
        }
    }

    private Object getBean(TaskInfo taskInfo) {
        return org.springframework.web.context.WebApplicationContext.class;
    }
}
