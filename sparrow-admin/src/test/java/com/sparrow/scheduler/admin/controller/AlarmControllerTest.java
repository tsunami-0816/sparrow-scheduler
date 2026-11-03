package com.sparrow.scheduler.admin.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sparrow.scheduler.admin.core.alarm.AlarmService;
import com.sparrow.scheduler.admin.mapper.AlarmConfigMapper;
import com.sparrow.scheduler.admin.mapper.AlarmRecordMapper;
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

import java.util.HashMap;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * P0 场景测试：告警触发
 * <p>
 * 验证 POST /api/alarm/trigger 调用 AlarmService.triggerAlarm 并返回成功。
 */
@ExtendWith(MockitoExtension.class)
class AlarmControllerTest {

    private MockMvc mockMvc;

    @Mock
    private AlarmService alarmService;

    @Mock
    private AlarmConfigMapper alarmConfigMapper;

    @Mock
    private AlarmRecordMapper alarmRecordMapper;

    @InjectMocks
    private AlarmController alarmController;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(alarmController).build();
    }

    @Test
    @DisplayName("P0-告警：手动触发告警返回成功")
    void triggerAlarm_returnsSuccess() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("scenario", "TASK_FAILURE");
        body.put("targetType", "TASK");
        body.put("targetId", 1001L);
        body.put("targetName", "p0-test-task");
        body.put("level", "ERROR");
        body.put("errorMsg", "execution timeout");
        body.put("detailUrl", "http://localhost:8080/tasks/1001/logs");

        mockMvc.perform(post("/api/alarm/trigger")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(alarmService).triggerAlarm(
                any(),
                eq("TASK"),
                eq(1001L),
                eq("p0-test-task"),
                eq("ERROR"),
                eq("execution timeout"),
                eq("http://localhost:8080/tasks/1001/logs")
        );
    }
}
