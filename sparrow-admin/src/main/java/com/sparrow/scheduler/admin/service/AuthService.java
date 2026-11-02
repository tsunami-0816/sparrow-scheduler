package com.sparrow.scheduler.admin.service;

import com.sparrow.scheduler.admin.dto.ChangePasswordDTO;
import com.sparrow.scheduler.admin.dto.LoginDTO;
import com.sparrow.scheduler.admin.dto.LoginVO;
import com.sparrow.scheduler.admin.dto.UserInfoVO;

/**
 * 认证服务接口
 */
public interface AuthService {

    /**
     * 用户登录
     *
     * @param loginDTO 登录信息
     * @return 登录结果（含 Token 和用户信息）
     */
    LoginVO login(LoginDTO loginDTO);

    /**
     * 获取当前登录用户信息
     *
     * @return 用户信息
     */
    UserInfoVO getCurrentUserInfo();

    /**
     * 修改当前用户密码
     *
     * @param dto 修改密码信息
     * @return 是否成功
     */
    boolean changePassword(ChangePasswordDTO dto);

    /**
     * 退出登录
     */
    void logout();
}
