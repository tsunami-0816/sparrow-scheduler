package com.sparrow.scheduler.admin.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 调度任务幂等记录实体（每个 taskId + triggerFireTime 只允许成功触发一次）
 */
@Data
@TableName("idempotent_record")
public class IdempotentRecord {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 调度任务ID
     */
    private Long taskId;

    /**
     * 触发时间戳（毫秒，预期触发时间）
     */
    private Long triggerFireTime;

    /**
     * 执行节点标识（IP:hostname）
     */
    private String execNode;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;
}
