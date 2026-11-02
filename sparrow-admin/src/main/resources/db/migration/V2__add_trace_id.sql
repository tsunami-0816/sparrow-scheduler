-- ====================================================
-- Flyway V2: 新增全链路追踪ID trace_id 字段
-- 适用: 生产环境增量迁移 (schema.sql 首次初始化已包含该字段)
-- ====================================================

-- scheduler_task 增加 trace_id
ALTER TABLE scheduler_task
    ADD COLUMN trace_id VARCHAR(64) DEFAULT NULL COMMENT '全链路追踪ID' AFTER task_id;

-- delay_message 增加 trace_id
ALTER TABLE delay_message
    ADD COLUMN trace_id VARCHAR(64) DEFAULT NULL COMMENT '全链路追踪ID' AFTER msg_id;

-- delay_message_dead 增加 trace_id
ALTER TABLE delay_message_dead
    ADD COLUMN trace_id VARCHAR(64) DEFAULT NULL COMMENT '全链路追踪ID' AFTER msg_id;
