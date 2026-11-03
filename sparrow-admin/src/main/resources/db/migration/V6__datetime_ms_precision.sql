-- V6: 延时消息时间列改为 DATETIME(3)，保留毫秒精度
-- 原因：延时消息触发漂移需要毫秒级测量，DATETIME 默认秒级精度会截断毫秒

ALTER TABLE delay_message
    MODIFY COLUMN expect_trigger_time DATETIME(3) DEFAULT NULL COMMENT '期望触发时间',
    MODIFY COLUMN actual_trigger_time DATETIME(3) DEFAULT NULL COMMENT '实际触发时间';

ALTER TABLE delay_message_dead
    MODIFY COLUMN expect_trigger_time DATETIME(3) DEFAULT NULL COMMENT '期望触发时间',
    MODIFY COLUMN actual_trigger_time DATETIME(3) DEFAULT NULL COMMENT '实际触发时间';
