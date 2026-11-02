package com.sparrow.scheduler.admin.dto;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户信息 VO（不包含密码）
 */
@Data
public class UserInfoVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long userId;

    private String username;

    private String role;

    private Integer status;

    private LocalDateTime createTime;

    /**
     * 从实体转换为 VO
     */
    public static UserInfoVO of(Long userId, String username, String role, Integer status, LocalDateTime createTime) {
        UserInfoVO vo = new UserInfoVO();
        vo.userId = userId;
        vo.username = username;
        vo.role = role;
        vo.status = status;
        vo.createTime = createTime;
        return vo;
    }
}
