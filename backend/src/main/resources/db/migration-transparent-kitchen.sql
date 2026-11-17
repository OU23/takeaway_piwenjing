-- =====================================================================
-- 堂食「透明厨房·品质看得见」模块
--   1) kitchen_live    后厨直播状态
--   2) quality_review  顾客对菜品/门店的品质评价
--   3) quality_task    系统汇总差评自动生成的改进任务单
--   4) shop_trace 扩展：批次号 / 检测结果 / 检测日期 / 证明编号
-- 可重复执行：建表用 IF NOT EXISTS，加列前先查 information_schema
-- =====================================================================
USE xingguang_delivery;

-- ---------------------------- 后厨直播 ----------------------------
CREATE TABLE IF NOT EXISTS kitchen_live (
    shop_id    BIGINT       NOT NULL,
    stream_url VARCHAR(512)          COMMENT '直播播放地址（HLS/WebRTC）',
    cover_img  VARCHAR(255)          COMMENT '直播封面',
    status     TINYINT      NOT NULL DEFAULT 0 COMMENT '0未开播 1直播中 2暂停',
    started_at DATETIME,
    updated_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (shop_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='透明厨房直播';

-- --------------------------- 品质评价 ---------------------------
CREATE TABLE IF NOT EXISTS quality_review (
    id         BIGINT       NOT NULL,
    shop_id    BIGINT       NOT NULL,
    user_id    BIGINT       NOT NULL,
    dish_id    BIGINT,
    dish_name  VARCHAR(64),
    rating     TINYINT      NOT NULL COMMENT '1-5',
    content    VARCHAR(500),
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_shop_time (shop_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='品质评价';

-- ------------------------- 改进任务单 -------------------------
CREATE TABLE IF NOT EXISTS quality_task (
    id          BIGINT       NOT NULL,
    shop_id     BIGINT       NOT NULL,
    source_type VARCHAR(16)  NOT NULL DEFAULT 'REVIEW' COMMENT 'REVIEW/RATING/MANUAL',
    source_id   BIGINT,
    title       VARCHAR(128) NOT NULL,
    detail      VARCHAR(500),
    priority    TINYINT      NOT NULL DEFAULT 2 COMMENT '1低 2中 3高',
    status      VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PROCESSING/DONE',
    result      VARCHAR(500)          COMMENT '商家回传的处理结果',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    handled_at  DATETIME,
    PRIMARY KEY (id),
    KEY idx_shop_status (shop_id, status, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='品质改进任务单';

-- ------------------- shop_trace 增加检测信息 -------------------
SET @sql = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE shop_trace ADD COLUMN batch_no VARCHAR(64) NULL COMMENT ''批次号''',
    'DO 0') FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'shop_trace' AND column_name = 'batch_no');
PREPARE s1 FROM @sql; EXECUTE s1; DEALLOCATE PREPARE s1;

SET @sql = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE shop_trace ADD COLUMN inspect_result VARCHAR(32) NULL COMMENT ''检测结果''',
    'DO 0') FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'shop_trace' AND column_name = 'inspect_result');
PREPARE s2 FROM @sql; EXECUTE s2; DEALLOCATE PREPARE s2;

SET @sql = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE shop_trace ADD COLUMN inspect_date DATE NULL COMMENT ''检测日期''',
    'DO 0') FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'shop_trace' AND column_name = 'inspect_date');
PREPARE s3 FROM @sql; EXECUTE s3; DEALLOCATE PREPARE s3;

SET @sql = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE shop_trace ADD COLUMN cert_no VARCHAR(64) NULL COMMENT ''检测报告编号''',
    'DO 0') FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'shop_trace' AND column_name = 'cert_no');
PREPARE s4 FROM @sql; EXECUTE s4; DEALLOCATE PREPARE s4;

-- ------------------------------ 演示数据 ------------------------------
INSERT INTO kitchen_live (shop_id, stream_url, status, started_at) VALUES
(101, 'https://live.example.com/kitchen/101.m3u8', 1, '2026-11-17 09:30:00'),
(102, 'https://live.example.com/kitchen/102.m3u8', 2, '2026-11-17 10:00:00'),
(105, NULL, 0, NULL),
(106, 'https://live.example.com/kitchen/106.m3u8', 1, '2026-11-17 08:50:00')
ON DUPLICATE KEY UPDATE stream_url = VALUES(stream_url), status = VALUES(status), started_at = VALUES(started_at);

UPDATE shop_trace SET batch_no = CONCAT('B2026', LPAD(id % 10000, 4, '0')),
       inspect_result = IF(verified = 1, '合格', '待检'),
       inspect_date = '2026-11-02',
       cert_no = CONCAT('JC-2026-', LPAD(id % 100000, 5, '0'))
WHERE shop_id IN (101, 102, 105, 106);

INSERT INTO quality_review (id, shop_id, user_id, dish_id, dish_name, rating, content, created_at) VALUES
(880001, 101, 10001, 301, '招牌辣子鸡', 5, '现炒的锅气很足，鸡肉不柴', '2026-11-15 12:20:00'),
(880002, 101, 10002, 303, '干锅花菜',   4, '份量足，稍微有点油',       '2026-11-16 19:05:00'),
(880003, 101, 10003, 304, '农家小炒肉', 2, '肉片偏老，等餐也比较久',   '2026-11-16 20:10:00'),
(880004, 102, 10001, 321, '鸡胸肉藜麦沙拉', 5, '食材新鲜，酱料分装很贴心', '2026-11-16 12:40:00'),
(880005, 106, 10002, 381, '满杯莓莓',   5, '果肉很足，甜度刚好',       '2026-11-16 15:30:00')
ON DUPLICATE KEY UPDATE content = VALUES(content), rating = VALUES(rating);

INSERT INTO quality_task (id, shop_id, source_type, source_id, title, detail, priority, status, result, created_at, handled_at) VALUES
(890001, 101, 'REVIEW', 880003, '「农家小炒肉」口感与出餐时长投诉',
 '顾客反馈肉片偏老、高峰期等餐较久，建议复核腌肉时间与高峰期备餐流程。', 3, 'PROCESSING', NULL, '2026-11-16 20:10:05', NULL),
(890002, 102, 'REVIEW', NULL, '酱料份量建议', '多名顾客提到酱料可再充足，已跟进。', 2, 'DONE',
 '已调整为独立酱料包，每份增加 15g。', '2026-11-10 11:00:00', '2026-11-12 09:30:00')
ON DUPLICATE KEY UPDATE status = VALUES(status), result = VALUES(result);
