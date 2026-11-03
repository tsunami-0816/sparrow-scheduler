package com.sparrow.scheduler.admin.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sparrow.scheduler.admin.dto.DelayMessageCreateDTO;
import com.sparrow.scheduler.admin.service.DelayMessageService;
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
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * P0 场景测试：延时消息投递
 * <p>
 * 验证 POST /api/delay-messages 投递延时消息返回 msgId。
 */
@ExtendWith(MockitoExtension.class)
class DelayMessageControllerTest {

    private MockMvc mockMvc;

    @Mock
    private DelayMessageService delayMessageService;

    @InjectMocks
    private DelayMessageController delayMessageController;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(delayMessageController).build();
    }

    @Test
    @DisplayName("P0-延时消息投递：返回 msgId")
    void deliverMessage_returnsMsgId() throws Exception {
        DelayMessageCreateDTO dto = new DelayMessageCreateDTO();
        dto.setTopic("order_timeout");
        dto.setBizId("ORDER_20261102_001");
        dto.setBody("{\"orderId\":123,\"userId\":789}");
        dto.setDelayMs(30000L);
        dto.setCallbackUrl("https://biz.example.com/callback");

        when(delayMessageService.deliverMessage(any(DelayMessageCreateDTO.class))).thenReturn(5001L);

        mockMvc.perform(post("/api/delay-messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").value(5001));
    }
}
