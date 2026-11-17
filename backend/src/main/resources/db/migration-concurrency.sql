-- 增量迁移：资金与订单并发保护（2026-11-17）
--
-- 背景（审查报告 P0-4）：
--   1) payment 表仅对 pay_no 唯一，对 order_id 无唯一约束 → 并发 prepay 可产生两条 SUCCESS；
--   2) 余额扣款是「读-改-写」，并发下后写覆盖前写 → 扣一次钱拿两笔订单 / 余额被压成负数；
--   3) 退款无 status 条件，并发取消可退两次。
-- 本次只做数据层兜底：为 payment.order_id 增加唯一索引。
-- 代码层的条件更新 / 原子 SQL / 异常回查见 PayService、BalanceChannel、OrderService。
--
-- 用法：mysql -uroot -p xingguang_delivery < migration-concurrency.sql
-- 可重复执行（先查 information_schema 再决定是否加索引）。

-- 数据清洗：若历史库已存在同一 order_id 的多条支付单，保留最早一条，其余标记删除。
-- 注意：执行前请先备份；如存在真实的重复成功支付，需人工对账而非直接删除。
UPDATE payment p
JOIN (
    SELECT order_id, MIN(created_at) AS min_created, MIN(id) AS keep_id
    FROM payment
    GROUP BY order_id
    HAVING COUNT(*) > 1
) dup ON p.order_id = dup.order_id AND p.id <> dup.keep_id
SET p.deleted = 1
WHERE p.deleted = 0;

-- 增加唯一索引（已存在则跳过）
SET @idx := (
    SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payment'
      AND INDEX_NAME = 'uk_order'
);
SET @ddl := IF(@idx = 0,
    'ALTER TABLE payment ADD UNIQUE KEY uk_order (order_id)',
    'SELECT ''uk_order 已存在，跳过'' AS msg');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
