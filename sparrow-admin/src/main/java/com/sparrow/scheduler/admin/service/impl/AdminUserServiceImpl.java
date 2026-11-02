package com.sparrow.scheduler.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sparrow.scheduler.admin.dto.AdminUserQueryDTO;
import com.sparrow.scheduler.admin.dto.UserAddDTO;
import com.sparrow.scheduler.admin.dto.UserUpdateDTO;
import com.sparrow.scheduler.admin.entity.AdminUser;
import com.sparrow.scheduler.admin.mapper.AdminUserMapper;
import com.sparrow.scheduler.admin.security.PasswordUtils;
import com.sparrow.scheduler.admin.service.AdminUserService;
import com.sparrow.scheduler.common.enums.ErrorCodeEnum;
import com.sparrow.scheduler.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class AdminUserServiceImpl extends BaseServiceImpl<AdminUserMapper, AdminUser> implements AdminUserService {

    @Override
    public AdminUser getByUserId(Long userId) {
        AdminUser user = baseMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCodeEnum.USER_NOT_FOUND);
        }
        return user;
    }

    @Override
    public AdminUser getByUsername(String username) {
        LambdaQueryWrapper<AdminUser> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AdminUser::getUsername, username);
        return baseMapper.selectOne(wrapper);
    }

    @Override
    public IPage<AdminUser> pageByStatus(Integer status, Integer current, Integer size) {
        Page<AdminUser> page = new Page<>(current, size);
        LambdaQueryWrapper<AdminUser> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(AdminUser::getStatus, status);
        wrapper.orderByDesc(AdminUser::getCreateTime);
        return baseMapper.selectPage(page, wrapper);
    }

    @Override
    public IPage<AdminUser> pageUsers(AdminUserQueryDTO queryDTO) {
        Page<AdminUser> page = new Page<>(queryDTO.getCurrent(), queryDTO.getSize());
        LambdaQueryWrapper<AdminUser> wrapper = new LambdaQueryWrapper<>();
        if (queryDTO.getUsername() != null && !queryDTO.getUsername().isEmpty()) {
            wrapper.like(AdminUser::getUsername, queryDTO.getUsername());
        }
        if (queryDTO.getRole() != null && !queryDTO.getRole().isEmpty()) {
            wrapper.eq(AdminUser::getRole, queryDTO.getRole());
        }
        if (queryDTO.getStatus() != null) {
            wrapper.eq(AdminUser::getStatus, queryDTO.getStatus());
        }
        wrapper.orderByDesc(AdminUser::getCreateTime);
        return baseMapper.selectPage(page, wrapper);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean createUser(UserAddDTO dto) {
        // 校验用户名是否已存在
        AdminUser existing = getByUsername(dto.getUsername());
        if (existing != null) {
            throw new BusinessException(ErrorCodeEnum.USERNAME_ALREADY_EXISTS);
        }

        AdminUser user = new AdminUser();
        user.setUsername(dto.getUsername());
        user.setPasswordHash(PasswordUtils.encode(dto.getPassword()));
        user.setRole(dto.getRole());
        user.setStatus(dto.getStatus() != null ? dto.getStatus() : 1);

        boolean success = save(user);
        log.info("创建用户: {}, 角色: {}", dto.getUsername(), dto.getRole());
        return success;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateUser(UserUpdateDTO dto) {
        AdminUser user = getByUserId(dto.getUserId());
        user.setRole(dto.getRole());
        if (dto.getStatus() != null) {
            user.setStatus(dto.getStatus());
        }

        boolean success = updateById(user);
        log.info("更新用户: {}, 角色: {}, 状态: {}", dto.getUserId(), dto.getRole(), dto.getStatus());
        return success;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean resetPassword(Long userId, String newPassword) {
        String passwordHash = PasswordUtils.encode(newPassword);
        return updatePassword(userId, passwordHash);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updatePassword(Long userId, String newPasswordHash) {
        AdminUser user = getByUserId(userId);
        user.setPasswordHash(newPasswordHash);
        int rows = baseMapper.updateById(user);
        log.info("更新用户密码: {}", userId);
        return rows > 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateRole(Long userId, String role) {
        AdminUser user = getByUserId(userId);
        user.setRole(role);
        int rows = baseMapper.updateById(user);
        log.info("更新用户角色: {}, 新角色: {}", userId, role);
        return rows > 0;
    }

    @Override
    protected void buildQueryWrapper(LambdaQueryWrapper<AdminUser> wrapper, AdminUser queryWrapper) {
        if (queryWrapper.getUsername() != null && !queryWrapper.getUsername().isEmpty()) {
            wrapper.like(AdminUser::getUsername, queryWrapper.getUsername());
        }
        if (queryWrapper.getRole() != null && !queryWrapper.getRole().isEmpty()) {
            wrapper.eq(AdminUser::getRole, queryWrapper.getRole());
        }
        if (queryWrapper.getStatus() != null) {
            wrapper.eq(AdminUser::getStatus, queryWrapper.getStatus());
        }
        wrapper.orderByDesc(AdminUser::getCreateTime);
    }
}
