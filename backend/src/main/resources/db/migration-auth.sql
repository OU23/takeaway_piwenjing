-- =====================================================================
-- 增量迁移：C 端账号体系（登录 / 注册）
-- 适用于已经跑过旧版 schema.sql 的库；全新库直接执行 schema.sql 即可。
-- 只做加法，不删除既有数据。
--
-- 幂等：加列 / 加索引前先查 information_schema，重复执行不会报
--       Duplicate column name / Duplicate key name。
-- 作用于当前连接的数据库，不硬编码库名。
-- =====================================================================

SET @db = DATABASE();

-- app_user.username
SET @n = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
          WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'app_user' AND COLUMN_NAME = 'username');
SET @sql = IF(@n = 0,
    'ALTER TABLE app_user ADD COLUMN username VARCHAR(32) DEFAULT NULL COMMENT ''登录账号'' AFTER id',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- app_user.email
SET @n = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
          WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'app_user' AND COLUMN_NAME = 'email');
SET @sql = IF(@n = 0,
    'ALTER TABLE app_user ADD COLUMN email VARCHAR(128) DEFAULT NULL COMMENT ''邮箱，可登录'' AFTER username',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- app_user.password_hash
SET @n = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS
          WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'app_user' AND COLUMN_NAME = 'password_hash');
SET @sql = IF(@n = 0,
    'ALTER TABLE app_user ADD COLUMN password_hash VARCHAR(255) DEFAULT NULL COMMENT ''PBKDF2 摘要'' AFTER email',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- phone 可空（重复 MODIFY 本身幂等）
ALTER TABLE app_user MODIFY COLUMN phone VARCHAR(20) DEFAULT NULL COMMENT '手机号，账号注册用户可为空';

-- 唯一键 uk_username
SET @n = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
          WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'app_user' AND INDEX_NAME = 'uk_username');
SET @sql = IF(@n = 0,
    'ALTER TABLE app_user ADD UNIQUE KEY uk_username (username)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 唯一键 uk_email
SET @n = (SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS
          WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'app_user' AND INDEX_NAME = 'uk_email');
SET @sql = IF(@n = 0,
    'ALTER TABLE app_user ADD UNIQUE KEY uk_email (email)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
