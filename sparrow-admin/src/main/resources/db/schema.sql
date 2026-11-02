-- ================================================
-- Sparrow Scheduler 数据库脚本
-- 数据库: MySQL 8.0
-- ================================================

CREATE DATABASE IF NOT EXISTS sparrow_scheduler DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;

USE sparrow_scheduler;

-- ================================================
-- 1. 任务元数据表
-- ================================================
DROP TABLE IF EXISTS scheduler_task;
CREATE TABLE scheduler_task (
    task_id              BIGINT          NOT NULL COMMENT '任务ID(雪花ID)',
    trace_id             VARCHAR(64)     DEFAULT NULL COMMENT '全链路追踪ID',
    task_name            VARCHAR(128)    NOT NULL COMMENT '任务名称',
    task_type            VARCHAR(32)     NOT NULL COMMENT '任务类型: CRON-定时, FIXED_RATE-固定频率, DELAY-延时',
    cron_expression      VARCHAR(64)     DEFAULT NULL COMMENT 'Cron表达式(CRON类型必填)',
    executor_app_id      BIGINT          DEFAULT NULL COMMENT '执行器应用ID',
    route_strategy       VARCHAR(32)     DEFAULT 'FIRST' COMMENT '路由策略: FIRST-第一个, ROUND_ROBIN-轮询, RANDOM-随机, CONSISTENT-一致性HASH',
    execute_mode         VARCHAR(32)     DEFAULT 'SINGLE' COMMENT '执行模式: SINGLE-单节点, BROADCAST-广播, SHARDING-分片',
    shard_count          INT             DEFAULT 0 COMMENT '分片数量(0表示自动按节点数分配)',
    weight_sharding      TINYINT         DEFAULT 0 COMMENT '是否按权重分配分片: 0-否, 1-是',
    block_strategy       VARCHAR(32)     DEFAULT 'DISCARD' COMMENT '阻塞策略: DISCARD-丢弃, EXECUTE-执行, OVERWRITE-覆盖',
    retry_count          TINYINT         DEFAULT 0 COMMENT '失败重试次数',
    retry_interval       INT             DEFAULT 0 COMMENT '重试间隔(秒)',
    retry_exponential_backoff TINYINT    DEFAULT 0 COMMENT '是否启用指数退避: 0-否, 1-是',
    retry_system_error_only   TINYINT    DEFAULT 0 COMMENT '是否仅系统异常重试: 0-否, 1-是',
    retry_on_timeout     TINYINT         DEFAULT 0 COMMENT '超时是否重试: 0-否, 1-是',
    timeout_seconds      INT             DEFAULT 60 COMMENT '超时时间(秒, 0表示不限制)',
    status              TINYINT         DEFAULT 0 COMMENT '状态: 0-停止, 1-运行中',
    create_time          DATETIME        DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME        DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    remark              VARCHAR(512)    DEFAULT NULL COMMENT '备注',
    task_param          MEDIUMTEXT      DEFAULT NULL COMMENT '任务参数(JSON格式)',
    deleted             TINYINT         DEFAULT 0 COMMENT '逻辑删除: 0-未删除, 1-已删除',
    PRIMARY KEY (task_id),
    KEY idx_task_type (task_type),
    KEY idx_status (status),
    KEY idx_executor_app_id (executor_app_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='任务元数据表';

-- ================================================
-- 2. 任务执行日志表
-- ================================================
DROP TABLE IF EXISTS scheduler_task_log;
CREATE TABLE scheduler_task_log (
    log_id               BIGINT          NOT NULL COMMENT '日志ID',
    task_id              BIGINT          NOT NULL COMMENT '任务ID',
    executor_address     VARCHAR(128)    DEFAULT NULL COMMENT '执行器地址(ip:port)',
    trigger_time         DATETIME        DEFAULT NULL COMMENT '触发时间',
    finish_time          DATETIME        DEFAULT NULL COMMENT '完成时间',
    cost_ms              BIGINT          DEFAULT NULL COMMENT '耗时(毫秒)',
    status              TINYINT         NOT NULL COMMENT '执行状态: 0-执行中, 1-成功, 2-失败, 3-超时',
    result              MEDIUMTEXT      DEFAULT NULL COMMENT '执行结果',
    error_msg           VARCHAR(2048)   DEFAULT NULL COMMENT '错误信息',
    exception_stack     TEXT            DEFAULT NULL COMMENT '异常堆栈',
    shard_index          INT             DEFAULT 0 COMMENT '分片索引',
    shard_total          INT             DEFAULT 1 COMMENT '总分片数',
    retry_count          INT             DEFAULT 0 COMMENT '重试次数(0表示首次执行)',
    is_retry             TINYINT         DEFAULT 0 COMMENT '是否重试日志: 0-否, 1-是',
    create_time          DATETIME        DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME        DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted             TINYINT         DEFAULT 0 COMMENT '逻辑删除: 0-未删除, 1-已删除',
    PRIMARY KEY (log_id),
    KEY idx_task_id (task_id),
    KEY idx_status (status),
    KEY idx_trigger_time (trigger_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='任务执行日志表';

-- ================================================
-- 3. 延时消息表
-- ================================================
DROP TABLE IF EXISTS delay_message;
CREATE TABLE delay_message (
    msg_id               BIGINT          NOT NULL COMMENT '消息ID',
    trace_id             VARCHAR(64)     DEFAULT NULL COMMENT '全链路追踪ID',
    topic                VARCHAR(128)    NOT NULL COMMENT '主题',
    biz_id               VARCHAR(128)    DEFAULT NULL COMMENT '业务ID',
    body                 MEDIUMTEXT      DEFAULT NULL COMMENT '消息体(JSON)',
    delay_ms             BIGINT          DEFAULT 0 COMMENT '延时时间(毫秒)',
    expect_trigger_time  DATETIME        DEFAULT NULL COMMENT '期望触发时间',
    actual_trigger_time  DATETIME        DEFAULT NULL COMMENT '实际触发时间',
    status              TINYINT         DEFAULT 0 COMMENT '状态: 0-待触发, 1-处理中, 2-成功, 3-失败, 4-死信',
    retry_count          TINYINT         DEFAULT 0 COMMENT '已重试次数',
    max_retry           TINYINT         DEFAULT 3 COMMENT '最大重试次数',
    callback_url         VARCHAR(512)    DEFAULT NULL COMMENT '回调地址',
    create_time          DATETIME        DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME        DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted             TINYINT         DEFAULT 0 COMMENT '逻辑删除: 0-未删除, 1-已删除',
    PRIMARY KEY (msg_id),
    KEY idx_topic (topic),
    KEY idx_status (status),
    KEY idx_expect_trigger_time (expect_trigger_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='延时消息表';

-- ================================================
-- 4. 死信消息表
-- ================================================
DROP TABLE IF EXISTS delay_message_dead;
CREATE TABLE delay_message_dead (
    msg_id               BIGINT          NOT NULL COMMENT '消息ID',
    trace_id             VARCHAR(64)     DEFAULT NULL COMMENT '全链路追踪ID',
    topic                VARCHAR(128)    NOT NULL COMMENT '主题',
    biz_id               VARCHAR(128)    DEFAULT NULL COMMENT '业务ID',
    body                 MEDIUMTEXT      DEFAULT NULL COMMENT '消息体(JSON)',
    delay_ms             BIGINT          DEFAULT 0 COMMENT '延时时间(毫秒)',
    expect_trigger_time  DATETIME        DEFAULT NULL COMMENT '期望触发时间',
    actual_trigger_time  DATETIME        DEFAULT NULL COMMENT '实际触发时间',
    status              TINYINT         DEFAULT 4 COMMENT '状态: 固定为4-死信',
    retry_count          TINYINT         DEFAULT 0 COMMENT '已重试次数',
    max_retry           TINYINT         DEFAULT 3 COMMENT '最大重试次数',
    callback_url         VARCHAR(512)    DEFAULT NULL COMMENT '回调地址',
    dead_reason          VARCHAR(1024)   DEFAULT NULL COMMENT '死信原因',
    dead_time            DATETIME        DEFAULT CURRENT_TIMESTAMP COMMENT '死信时间',
    create_time          DATETIME        DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME        DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted             TINYINT         DEFAULT 0 COMMENT '逻辑删除: 0-未删除, 1-已删除',
    PRIMARY KEY (msg_id),
    KEY idx_topic (topic),
    KEY idx_dead_time (dead_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='死信消息表';

-- ================================================
-- 5. 执行器应用表
-- ================================================
DROP TABLE IF EXISTS executor_app;
CREATE TABLE executor_app (
    app_id               BIGINT          NOT NULL COMMENT '应用ID',
    app_name             VARCHAR(64)     NOT NULL COMMENT '应用名称',
    app_desc             VARCHAR(512)    DEFAULT NULL COMMENT '应用描述',
    route_strategy       VARCHAR(32)     DEFAULT 'FIRST' COMMENT '默认路由策略',
    status              TINYINT         DEFAULT 1 COMMENT '状态: 0-禁用, 1-启用',
    create_time          DATETIME        DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME        DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted             TINYINT         DEFAULT 0 COMMENT '逻辑删除: 0-未删除, 1-已删除',
    PRIMARY KEY (app_id),
    UNIQUE KEY uk_app_name (app_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='执行器应用表';

-- ================================================
-- 6. 执行器节点表
-- ================================================
DROP TABLE IF EXISTS executor_node;
CREATE TABLE executor_node (
    node_id              BIGINT          NOT NULL COMMENT '节点ID',
    app_id               BIGINT          NOT NULL COMMENT '应用ID',
    address              VARCHAR(128)    NOT NULL COMMENT '节点地址(ip:port)',
    weight               INT             DEFAULT 100 COMMENT '权重',
    last_heartbeat       DATETIME        DEFAULT NULL COMMENT '最后心跳时间',
    status              TINYINT         DEFAULT 0 COMMENT '状态: 0-离线, 1-在线',
    manual_offline      TINYINT         DEFAULT 0 COMMENT '是否手动下线: 0-否, 1-是（心跳不自动恢复）',
    create_time          DATETIME        DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME        DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted             TINYINT         DEFAULT 0 COMMENT '逻辑删除: 0-未删除, 1-已删除',
    PRIMARY KEY (node_id),
    UNIQUE KEY uk_address (address),
    KEY idx_app_id (app_id),
    KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='执行器节点表';

-- ================================================
-- 7. 系统用户表
-- ================================================
DROP TABLE IF EXISTS sys_user;
CREATE TABLE sys_user (
    user_id              BIGINT          NOT NULL COMMENT '用户ID',
    username             VARCHAR(64)     NOT NULL COMMENT '用户名',
    password_hash        VARCHAR(128)    NOT NULL COMMENT '密码哈希',
    role                 VARCHAR(32)     DEFAULT 'USER' COMMENT '角色: ADMIN-管理员, USER-普通用户',
    status              TINYINT         DEFAULT 1 COMMENT '状态: 0-禁用, 1-启用',
    create_time          DATETIME        DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME        DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted             TINYINT         DEFAULT 0 COMMENT '逻辑删除: 0-未删除, 1-已删除',
    PRIMARY KEY (user_id),
    UNIQUE KEY uk_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统用户表';

-- ================================================
-- 初始化数据说明
-- ================================================
-- 初始管理员账号（admin / 123456）由应用启动时的 DataInitializer 自动创建
--   - 可通过环境变量 INIT_ADMIN_USERNAME / INIT_ADMIN_PASSWORD 修改默认账号
--   - Docker Compose 部署时，在 .env 中配置即可生效
--   - 若要重置密码：删除 sys_user 表中的 admin 行，重启调度中心即可重新创建
-- ================================================
