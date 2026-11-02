package com.sparrow.scheduler.admin.controller;

import com.sparrow.scheduler.admin.dto.ChangePasswordDTO;
import com.sparrow.scheduler.admin.dto.LoginDTO;
import com.sparrow.scheduler.admin.dto.LoginVO;
import com.sparrow.scheduler.admin.dto.UserInfoVO;
import com.sparrow.scheduler.admin.service.AuthService;
import com.sparrow.scheduler.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 认证控制器
 * <p>
 * 提供用户登录、登出、获取用户信息、修改密码等接口。
 */
@Slf4j
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "认证管理", description = "登录、登出、用户信息、修改密码")
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    @Operation(summary = "用户登录")
    public Result<LoginVO> login(@Valid @RequestBody LoginDTO loginDTO) {
        return Result.success(authService.login(loginDTO));
    }

    @GetMapping("/info")
    @Operation(summary = "获取当前登录用户信息")
    public Result<UserInfoVO> info() {
        return Result.success(authService.getCurrentUserInfo());
    }

    @PostMapping("/change-password")
    @Operation(summary = "修改当前用户密码")
    public Result<Void> changePassword(@Valid @RequestBody ChangePasswordDTO dto) {
        authService.changePassword(dto);
        return Result.success();
    }

    @PostMapping("/logout")
    @Operation(summary = "退出登录")
    public Result<Void> logout() {
        authService.logout();
        return Result.success();
    }
}
