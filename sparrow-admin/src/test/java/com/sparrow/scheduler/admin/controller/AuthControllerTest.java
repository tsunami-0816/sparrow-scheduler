package com.sparrow.scheduler.admin.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sparrow.scheduler.admin.dto.LoginDTO;
import com.sparrow.scheduler.admin.dto.LoginVO;
import com.sparrow.scheduler.admin.dto.UserInfoVO;
import com.sparrow.scheduler.admin.service.AuthService;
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
 * P0 场景测试：登录
 * <p>
 * 验证 POST /api/auth/login 在合法凭据下返回 token，在空密码时返回校验错误。
 * 使用 standalone MockMvc + Mockito，不依赖真实数据库/Redis。
 */
@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    private MockMvc mockMvc;

    @Mock
    private AuthService authService;

    @InjectMocks
    private AuthController authController;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(authController).build();
    }

    @Test
    @DisplayName("P0-登录：合法用户名密码返回 token")
    void login_withValidCredentials_returnsToken() throws Exception {
        // given
        LoginDTO dto = new LoginDTO();
        dto.setUsername("admin");
        dto.setPassword("123456");

        UserInfoVO userInfo = new UserInfoVO();
        userInfo.setUsername("admin");
        userInfo.setRole("ADMIN");
        LoginVO loginVO = new LoginVO("mock-jwt-token", 7200L, userInfo);

        when(authService.login(any(LoginDTO.class))).thenReturn(loginVO);

        // when + then
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.token").value("mock-jwt-token"))
                .andExpect(jsonPath("$.data.expiresIn").value(7200))
                .andExpect(jsonPath("$.data.userInfo.username").value("admin"));
    }

    @Test
    @DisplayName("P0-登录：密码为空返回 400 校验错误")
    void login_withBlankPassword_returnsBadRequest() throws Exception {
        LoginDTO dto = new LoginDTO();
        dto.setUsername("admin");
        dto.setPassword("");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isBadRequest());
    }
}
