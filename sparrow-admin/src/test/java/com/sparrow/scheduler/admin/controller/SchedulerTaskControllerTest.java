package com.sparrow.scheduler.admin.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sparrow.scheduler.admin.core.scheduler.TaskSchedulerEngine;
import com.sparrow.scheduler.admin.entity.SchedulerTask;
import com.sparrow.scheduler.admin.service.SchedulerTaskLogService;
import com.sparrow.scheduler.admin.service.SchedulerTaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * P0 场景测试：创建任务 + 手动触发
 * <p>
 * 1. POST /api/tasks 创建任务成功返回 taskId
 * 2. POST /api/tasks/{taskId}/execute 手动触发一次
 */
@ExtendWith(MockitoExtension.class)
class SchedulerTaskControllerTest {

    private MockMvc mockMvc;

    @Mock
    private SchedulerTaskService taskService;

    @Mock
    private TaskSchedulerEngine schedulerEngine;

    @Mock
    private SchedulerTaskLogService taskLogService;

    @InjectMocks
    private SchedulerTaskController taskController;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(taskController).build();
    }

    @Test
    @DisplayName("P0-创建任务：提交任务返回 taskId")
    void createTask_returnsTaskId() throws Exception {
        SchedulerTask task = new SchedulerTask();
        task.setTaskId(1001L);
        task.setTaskName("p0-test-task");
        task.setTaskType("CRON");
        task.setCronExpression("0/30 * * * * ?");
        task.setStatus(1);

        when(taskService.save(any(SchedulerTask.class))).thenReturn(true);

        mockMvc.perform(post("/api/tasks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(task)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").value(1001));

        verify(taskService).save(any(SchedulerTask.class));
        verify(schedulerEngine).registerTask(any(SchedulerTask.class));
    }

    @Test
    @DisplayName("P0-触发：手动执行任务调用 triggerOnceImmediately")
    void executeTask_callsTriggerOnceImmediately() throws Exception {
        Long taskId = 1001L;

        mockMvc.perform(post("/api/tasks/{taskId}/execute", taskId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(schedulerEngine).triggerOnceImmediately(taskId);
    }
}
