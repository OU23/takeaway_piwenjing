-- =====================================================================
-- 增量迁移：邀请风控最小版（同 IP 频控 + 注册 IP 留痕）
-- 适用于已跑过 migration-invite.sql 的库；全新库 schema.sql 已含该列。
--
-- MySQL 不支持 ADD COLUMN IF NOT EXISTS，用 information_schema 判断后动态执行，
-- 保证脚本可重复运行。
-- =====================================================================

SET @col_exists = (
    SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'invite_relation'
      AND COLUMN_NAME = 'register_ip'
);

SET @sql = IF(@col_exists = 0,
    'ALTER TABLE invite_relation ADD COLUMN register_ip VARCHAR(64) COMMENT ''注册来源 IP（风控留痕，后台可见）'' AFTER invite_code',
    'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
