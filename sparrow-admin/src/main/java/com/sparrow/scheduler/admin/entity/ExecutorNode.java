package com.sparrow.scheduler.admin.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("executor_node")
public class ExecutorNode extends AdminBaseEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long nodeId;

    /**
     * 命名空间ID（多租户隔离）
     */
    private Long namespaceId;

    private Long appId;

    private String address;

    private Integer weight;

    private LocalDateTime lastHeartbeat;

    private Integer status;

    /**
     * 是否手动下线: 0-否, 1-是（心跳不自动恢复为在线）
     */
    private Integer manualOffline;
}
