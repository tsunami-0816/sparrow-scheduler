package com.sparrow.scheduler.admin.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.sparrow.scheduler.admin.dto.AdminUserQueryDTO;
import com.sparrow.scheduler.admin.dto.UserAddDTO;
import com.sparrow.scheduler.admin.dto.UserUpdateDTO;
import com.sparrow.scheduler.admin.entity.AdminUser;

public interface AdminUserService extends BaseService<AdminUser> {

    AdminUser getByUserId(Long userId);

    AdminUser getByUsername(String username);

    IPage<AdminUser> pageByStatus(Integer status, Integer current, Integer size);

    boolean updatePassword(Long userId, String newPasswordHash);

    boolean updateRole(Long userId, String role);

    /**
     * 分页查询用户（支持按用户名、角色、状态筛选）
     */
    IPage<AdminUser> pageUsers(AdminUserQueryDTO queryDTO);

    /**
     * 创建用户（密码使用 BCrypt 加密）
     */
    boolean createUser(UserAddDTO dto);

    /**
     * 更新用户信息（角色、状态）
     */
    boolean updateUser(UserUpdateDTO dto);

    /**
     * 重置用户密码（明文密码，内部加密）
     */
    boolean resetPassword(Long userId, String newPassword);
}
