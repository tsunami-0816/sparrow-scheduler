-- ====================================================
-- Flyway V4: 命名空间(Namespace)基础结构落地
-- 说明:
--   1. 新建 namespace 表，用于多租户资源隔离
--   2. 为 9 张核心业务表增加 namespace_id 列(NOT NULL DEFAULT 1, 全部归属 default namespace)
--   3. 所有 namespace_id 列加普通索引，加速按租户过滤
--   注意: 全部 ALTER 用「列不存在才加」的幂等模式，避免与 schema.sql 冲突
-- ====================================================

-- 1. namespace 表
CREATE TABLE IF NOT EXISTS namespace (
    namespace_id         BIGINT          NOT NULL COMMENT '命名空间ID(雪花ID)',
    name                 VARCHAR(64)     NOT NULL COMMENT '命名空间名称(全局唯一)',
    owner                VARCHAR(64)     DEFAULT NULL COMMENT '负责人',
    quota_task           INT             DEFAULT 0 COMMENT '任务配额(0表示不限制)',
    quota_msg_per_day    INT             DEFAULT 0 COMMENT '每日延时消息配额(0表示不限制)',
    create_time          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time          DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted              TINYINT         NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0-未删除, 1-已删除',
    PRIMARY KEY (namespace_id),
    UNIQUE KEY uk_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='命名空间表';

-- 初始化默认命名空间: 固定 namespace_id=1, name=default
INSERT IGNORE INTO namespace (namespace_id, name, owner, quota_task, quota_msg_per_day)
VALUES (1, 'default', 'system', 0, 0);

-- 2. 9 张核心业务表: 增加 namespace_id 列 + 默认值 1(归属 default) + 索引
--    使用「先查 information_schema 再动态执行」的幂等模式，列已存在时跳过

-- 2.1 scheduler_task
SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'scheduler_task' AND column_name = 'namespace_id');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE scheduler_task ADD COLUMN namespace_id BIGINT NOT NULL DEFAULT 1 COMMENT ''命名空间ID'' AFTER trace_id, ADD INDEX idx_namespace_id (namespace_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.2 scheduler_task_log
SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'scheduler_task_log' AND column_name = 'namespace_id');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE scheduler_task_log ADD COLUMN namespace_id BIGINT NOT NULL DEFAULT 1 COMMENT ''命名空间ID'' AFTER task_id, ADD INDEX idx_namespace_id (namespace_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.3 delay_message
SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'delay_message' AND column_name = 'namespace_id');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE delay_message ADD COLUMN namespace_id BIGINT NOT NULL DEFAULT 1 COMMENT ''命名空间ID'' AFTER trace_id, ADD INDEX idx_namespace_id (namespace_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.4 delay_message_dead
SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'delay_message_dead' AND column_name = 'namespace_id');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE delay_message_dead ADD COLUMN namespace_id BIGINT NOT NULL DEFAULT 1 COMMENT ''命名空间ID'' AFTER trace_id, ADD INDEX idx_namespace_id (namespace_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.5 executor_app
SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'executor_app' AND column_name = 'namespace_id');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE executor_app ADD COLUMN namespace_id BIGINT NOT NULL DEFAULT 1 COMMENT ''命名空间ID'' AFTER app_id, ADD INDEX idx_namespace_id (namespace_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.6 executor_node
SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'executor_node' AND column_name = 'namespace_id');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE executor_node ADD COLUMN namespace_id BIGINT NOT NULL DEFAULT 1 COMMENT ''命名空间ID'' AFTER node_id, ADD INDEX idx_namespace_id (namespace_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.7 alarm_config
SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'alarm_config' AND column_name = 'namespace_id');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE alarm_config ADD COLUMN namespace_id BIGINT NOT NULL DEFAULT 1 COMMENT ''命名空间ID'' AFTER config_id, ADD INDEX idx_namespace_id (namespace_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.8 alarm_record
SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'alarm_record' AND column_name = 'namespace_id');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE alarm_record ADD COLUMN namespace_id BIGINT NOT NULL DEFAULT 1 COMMENT ''命名空间ID'' AFTER record_id, ADD INDEX idx_namespace_id (namespace_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.9 sys_user（实体 AdminUser 映射的表名为 sys_user）
SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'sys_user' AND column_name = 'namespace_id');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE sys_user ADD COLUMN namespace_id BIGINT NOT NULL DEFAULT 1 COMMENT ''命名空间ID'' AFTER user_id, ADD INDEX idx_namespace_id (namespace_id)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
