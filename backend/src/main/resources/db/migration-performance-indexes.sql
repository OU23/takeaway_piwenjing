-- =====================================================================
-- 高频查询索引（幂等迁移）
-- 作用于当前连接的数据库；MySQL 不支持 CREATE INDEX IF NOT EXISTS，
-- 用 information_schema 判断后再动态执行。
-- =====================================================================

-- 首页批量商品：WHERE shop_id IN (...) 后按 sold_out / month_sales 派生热销榜
SET @idx_exists = (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'dish' AND INDEX_NAME = 'idx_dish_shop_sales'
);
SET @sql = IF(@idx_exists = 0,
    'CREATE INDEX idx_dish_shop_sales ON dish (shop_id, sold_out, month_sales)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 订单列表：按用户 + 时间倒序翻页
SET @idx_exists = (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'orders' AND INDEX_NAME = 'idx_orders_user_created'
);
SET @sql = IF(@idx_exists = 0,
    'CREATE INDEX idx_orders_user_created ON orders (user_id, created_at)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 邀请有效人数：WHERE inviter_id = ? AND status <> ''REVOKED'
SET @idx_exists = (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'invite_relation' AND INDEX_NAME = 'idx_inviter_status'
);
SET @sql = IF(@idx_exists = 0,
    'CREATE INDEX idx_inviter_status ON invite_relation (inviter_id, status)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 客服增量轮询：conversation_id + id 已有 idx_conv_id；此处补消息时间排序
SET @idx_exists = (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'cs_message' AND INDEX_NAME = 'idx_conv_created'
);
SET @sql = IF(@idx_exists = 0,
    'CREATE INDEX idx_conv_created ON cs_message (conversation_id, created_at)',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
