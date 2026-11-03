package com.sparrow.scheduler.admin.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.sparrow.scheduler.admin.dto.AdminUserQueryDTO;
import com.sparrow.scheduler.admin.dto.ResetPasswordDTO;
import com.sparrow.scheduler.admin.dto.UserAddDTO;
import com.sparrow.scheduler.admin.dto.UserInfoVO;
import com.sparrow.scheduler.admin.dto.UserUpdateDTO;
import com.sparrow.scheduler.admin.entity.AdminUser;
import com.sparrow.scheduler.admin.service.AdminUserService;
import com.sparrow.scheduler.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 用户管理控制器
 * <p>
 * 提供用户的增删改查、重置密码等管理接口。
 */
@Slf4j
@RestController
@RequestMapping("/api/sys-user")
@RequiredArgsConstructor
@Tag(name = "用户管理", description = "用户的增删改查、重置密码")
public class SysUserController {

    private final AdminUserService adminUserService;

    @GetMapping("/page")
    @Operation(summary = "分页查询用户列表")
    public Result<IPage<UserInfoVO>> page(AdminUserQueryDTO queryDTO) {
        IPage<AdminUser> page = adminUserService.pageUsers(queryDTO);
        // 转换为 VO 隐藏密码字段
        IPage<UserInfoVO> voPage = page.convert(this::toUserInfoVO);
        return Result.success(voPage);
    }

    @GetMapping("/{userId}")
    @Operation(summary = "获取用户详情")
    public Result<UserInfoVO> getById(@PathVariable Long userId) {
        AdminUser user = adminUserService.getByUserId(userId);
        return Result.success(toUserInfoVO(user));
    }

    @PostMapping
    @Operation(summary = "新增用户")
    public Result<Void> add(@Valid @RequestBody UserAddDTO dto) {
        adminUserService.createUser(dto);
        return Result.success();
    }

    @PutMapping
    @Operation(summary = "编辑用户")
    public Result<Void> update(@Valid @RequestBody UserUpdateDTO dto) {
        adminUserService.updateUser(dto);
        return Result.success();
    }

    @DeleteMapping("/{userId}")
    @Operation(summary = "删除用户")
    public Result<Void> delete(@PathVariable Long userId) {
        AdminUser user = adminUserService.getById(userId);
        if (user == null) {
            return Result.error(404, "用户不存在");
        }
        if ("admin".equalsIgnoreCase(user.getUsername())) {
            return Result.error(400, "管理员账号不可删除");
        }
        adminUserService.removeById(userId);
        log.info("删除用户: {}", userId);
        return Result.success();
    }

    @DeleteMapping("/batch")
    @Operation(summary = "批量删除用户")
    public Result<Void> deleteBatch(@RequestBody List<Long> userIds) {
        List<AdminUser> users = adminUserService.listByIds(userIds);
        boolean containsAdmin = users.stream()
                .anyMatch(u -> "admin".equalsIgnoreCase(u.getUsername()));
        if (containsAdmin) {
            return Result.error(400, "管理员账号不可删除");
        }
        adminUserService.removeByIds(userIds);
        log.info("批量删除用户: {}", userIds);
        return Result.success();
    }

    @PostMapping("/reset-password")
    @Operation(summary = "重置用户密码")
    public Result<Void> resetPassword(@Valid @RequestBody ResetPasswordDTO dto) {
        adminUserService.resetPassword(dto.getUserId(), dto.getNewPassword());
        log.info("重置用户密码: {}", dto.getUserId());
        return Result.success();
    }

    @GetMapping("/all")
    @Operation(summary = "查询所有用户（下拉选择用）")
    public Result<List<UserInfoVO>> listAll() {
        List<AdminUser> users = adminUserService.list();
        List<UserInfoVO> voList = users.stream()
                .map(this::toUserInfoVO)
                .collect(Collectors.toList());
        return Result.success(voList);
    }

    /**
     * 实体转 VO
     */
    private UserInfoVO toUserInfoVO(AdminUser user) {
        UserInfoVO vo = new UserInfoVO();
        vo.setUserId(user.getUserId());
        vo.setUsername(user.getUsername());
        vo.setRole(user.getRole());
        vo.setStatus(user.getStatus());
        vo.setCreateTime(user.getCreateTime());
        return vo;
    }
}
