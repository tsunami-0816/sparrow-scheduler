package com.sparrow.scheduler.admin.service.impl;

import com.sparrow.scheduler.admin.dto.ChangePasswordDTO;
import com.sparrow.scheduler.admin.dto.LoginDTO;
import com.sparrow.scheduler.admin.dto.LoginVO;
import com.sparrow.scheduler.admin.dto.UserInfoVO;
import com.sparrow.scheduler.admin.entity.AdminUser;
import com.sparrow.scheduler.admin.security.JwtUtils;
import com.sparrow.scheduler.admin.security.PasswordUtils;
import com.sparrow.scheduler.admin.security.UserContext;
import com.sparrow.scheduler.admin.service.AdminUserService;
import com.sparrow.scheduler.admin.service.AuthService;
import com.sparrow.scheduler.common.enums.ErrorCodeEnum;
import com.sparrow.scheduler.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 认证服务实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final AdminUserService adminUserService;
    private final JwtUtils jwtUtils;

    @Override
    public LoginVO login(LoginDTO loginDTO) {
        // 查询用户
        AdminUser user = adminUserService.getByUsername(loginDTO.getUsername());
        if (user == null) {
            throw new BusinessException(ErrorCodeEnum.USER_NOT_FOUND, "用户不存在");
        }

        // 校验密码
        if (!PasswordUtils.matches(loginDTO.getPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCodeEnum.PASSWORD_ERROR, "用户名或密码错误");
        }

        // 校验状态
        if (user.getStatus() != null && user.getStatus() != 1) {
            throw new BusinessException(ErrorCodeEnum.USER_DISABLED, "账号已被禁用，请联系管理员");
        }

        // 生成 Token
        String token = jwtUtils.generateToken(user.getUserId(), user.getUsername(), user.getRole());

        // 构建用户信息
        UserInfoVO userInfo = UserInfoVO.of(
                user.getUserId(),
                user.getUsername(),
                user.getRole(),
                user.getStatus(),
                user.getCreateTime()
        );

        log.info("用户登录成功: {}", user.getUsername());

        return new LoginVO(token, jwtUtils.getExpiration(), userInfo);
    }

    @Override
    public UserInfoVO getCurrentUserInfo() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(ErrorCodeEnum.UNAUTHORIZED, "未登录");
        }

        AdminUser user = adminUserService.getByUserId(userId);

        return UserInfoVO.of(
                user.getUserId(),
                user.getUsername(),
                user.getRole(),
                user.getStatus(),
                user.getCreateTime()
        );
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean changePassword(ChangePasswordDTO dto) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException(ErrorCodeEnum.UNAUTHORIZED, "未登录");
        }

        AdminUser user = adminUserService.getByUserId(userId);

        // 校验原密码
        if (!PasswordUtils.matches(dto.getOldPassword(), user.getPasswordHash())) {
            throw new BusinessException(ErrorCodeEnum.PASSWORD_ERROR, "原密码错误");
        }

        // 更新密码
        String newPasswordHash = PasswordUtils.encode(dto.getNewPassword());
        boolean success = adminUserService.updatePassword(userId, newPasswordHash);

        log.info("用户修改密码: {}", user.getUsername());
        return success;
    }

    @Override
    public void logout() {
        // JWT 是无状态的，客户端清除 Token 即可
        // 如需服务端失效，可基于 Redis 实现 Token 黑名单
        String username = UserContext.getUsername();
        log.info("用户退出登录: {}", username);
    }
}
