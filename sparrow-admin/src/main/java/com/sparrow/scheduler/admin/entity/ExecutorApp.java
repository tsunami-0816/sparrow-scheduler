package com.sparrow.scheduler.admin.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("executor_app")
public class ExecutorApp extends AdminBaseEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long appId;

    /**
     * 命名空间ID（多租户隔离）
     */
    private Long namespaceId;

    private String appName;

    private String appDesc;

    private String routeStrategy;

    private Integer status;
}
