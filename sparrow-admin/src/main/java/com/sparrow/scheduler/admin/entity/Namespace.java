package com.sparrow.scheduler.admin.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 命名空间（租户）实体
 */
@Data
@TableName("namespace")
public class Namespace {

    @TableId(type = IdType.ASSIGN_ID)
    private Long namespaceId;

    /**
     * 命名空间名称（全局唯一）
     */
    private String name;

    /**
     * 负责人
     */
    private String owner;

    /**
     * 任务配额（0=不限制）
     */
    private Integer quotaTask;

    /**
     * 每日延时消息配额（0=不限制）
     */
    private Integer quotaMsgPerDay;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    @TableLogic
    private Integer deleted;
}
