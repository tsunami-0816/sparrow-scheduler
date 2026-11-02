-- ====================================================
-- Flyway V5: scheduler_task 增加 executor_handler 列
-- 说明:
--   executor_handler 存储执行器侧 @SparrowJob(name=...) 的 name，
--   调度中心调用执行器时将该值作为 jobName 传给执行器，
--   执行器据此从 JobRegistry 查找对应处理方法。
--   区别于 task_name（仅用于展示），executor_handler 是执行器侧的真实任务唯一标识。
--   采用「列不存在才加」的幂等模式，避免与 schema.sql 冲突。
-- ====================================================

SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'scheduler_task' AND column_name = 'executor_handler');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE scheduler_task ADD COLUMN executor_handler VARCHAR(128) DEFAULT NULL COMMENT ''执行器任务标识(对应@SparrowJob的name)'' AFTER task_name, ADD INDEX idx_executor_handler (executor_handler)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
