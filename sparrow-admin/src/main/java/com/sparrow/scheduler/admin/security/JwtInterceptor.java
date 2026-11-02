package com.sparrow.scheduler.admin.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sparrow.scheduler.admin.context.NamespaceContext;
import com.sparrow.scheduler.admin.entity.AdminUser;
import com.sparrow.scheduler.admin.mapper.AdminUserMapper;
import com.sparrow.scheduler.common.result.Result;
import com.sparrow.scheduler.common.result.ResultCode;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;

/**
 * JWT 认证拦截器
 * <p>
 * 校验请求头中的 Token，解析用户信息并设置到 UserContext 以及 NamespaceContext（多租户）。
 * 登录接口、actuator 等路径放行。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtInterceptor implements HandlerInterceptor {

    private final JwtUtils jwtUtils;
    private final JwtProperties jwtProperties;
    private final AdminUserMapper adminUserMapper;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 从请求头获取 Token
        String header = request.getHeader(jwtProperties.getHeader());
        if (!StringUtils.hasText(header) || !header.startsWith(jwtProperties.getTokenPrefix() + " ")) {
            return writeUnauthorized(response, "请先登录");
        }

        // 提取 Token（去掉 Bearer 前缀）
        String token = header.substring(jwtProperties.getTokenPrefix().length() + 1);
        if (!StringUtils.hasText(token)) {
            return writeUnauthorized(response, "Token不能为空");
        }

        // 校验 Token
        if (!jwtUtils.validateToken(token)) {
            return writeUnauthorized(response, "Token无效或已过期，请重新登录");
        }

        // 解析用户信息并设置到上下文
        try {
            Claims claims = jwtUtils.parseToken(token);
            Long userId = ((Number) claims.get("userId")).longValue();
            String username = claims.getSubject();
            String role = (String) claims.get("role");
            UserContext.set(new UserContext.LoginUser(userId, username, role));

            // ---- Namespace: 根据 userId 查询 namespaceId 放入 ThreadLocal ----
            Long namespaceId = null;
            try {
                AdminUser user = adminUserMapper.selectById(userId);
                if (user != null && user.getNamespaceId() != null) {
                    namespaceId = user.getNamespaceId();
                }
            } catch (Exception ex) {
                log.warn("查询用户namespaceId失败，采用默认: userId={}, error={}", userId, ex.getMessage());
            }
            NamespaceContext.setIfAbsent(namespaceId);

            return true;
        } catch (Exception e) {
            log.warn("Token解析失败: {}", e.getMessage());
            return writeUnauthorized(response, "Token解析失败，请重新登录");
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        // 清除 ThreadLocal，防止内存泄漏
        UserContext.clear();
        NamespaceContext.clear();
    }

    /**
     * 返回 401 未授权响应
     */
    private boolean writeUnauthorized(HttpServletResponse response, String message) throws Exception {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        Result<Void> result = Result.error(ResultCode.UNAUTHORIZED, message);
        response.getWriter().write(objectMapper.writeValueAsString(result));
        return false;
    }
}
