package com.sparrow.scheduler.admin.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
public class AdminUser extends AdminBaseEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long userId;

    /**
     * 命名空间ID（多租户隔离）
     */
    private Long namespaceId;

    private String username;

    private String passwordHash;

    private String role;

    private Integer status;
}
