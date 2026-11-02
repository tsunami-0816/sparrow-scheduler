-- ====================================================
-- Flyway V3: 幂等去重表 (Redis 异常时的 DB 兜底)
-- ====================================================

-- 1. 调度任务触发幂等表：每个「taskId + triggerFireTime」只能成功执行一次
CREATE TABLE IF NOT EXISTS idempotent_record (
    id                 BIGINT          NOT NULL COMMENT '主键(雪花ID)',
    task_id            BIGINT          NOT NULL COMMENT '任务ID',
    trigger_fire_time  BIGINT          NOT NULL COMMENT '触发时间戳(毫秒, 预期 triggerTime)',
    exec_node          VARCHAR(128)    DEFAULT NULL COMMENT '执行节点标识(IP:hostname)',
    create_time        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_task_fire_time (task_id, trigger_fire_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='调度任务幂等记录表';

-- 2. 延时消息触发幂等表：每条消息的 msgId 只允许成功触发一次
CREATE TABLE IF NOT EXISTS delay_message_idempotent (
    id                 BIGINT          NOT NULL COMMENT '主键(雪花ID)',
    msg_id             BIGINT          NOT NULL COMMENT '延时消息ID',
    exec_node          VARCHAR(128)    DEFAULT NULL COMMENT '执行节点标识',
    create_time        DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_msg_id (msg_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='延时消息幂等记录表';
