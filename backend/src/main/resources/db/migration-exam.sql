-- =====================================================================
-- 外卖考试：题库与成绩记录（幂等迁移）
-- 作用于当前连接的数据库，不硬编码库名；可重复执行。
-- =====================================================================
CREATE TABLE IF NOT EXISTS exam_question (
    id           BIGINT       NOT NULL,
    type         VARCHAR(16)  NOT NULL DEFAULT 'SINGLE' COMMENT 'SINGLE 单选',
    stem         VARCHAR(500) NOT NULL COMMENT '题干',
    options_json TEXT         NOT NULL COMMENT '选项 JSON 数组：{key,text}',
    answer       VARCHAR(32)  NOT NULL COMMENT '正确答案选项 key',
    explanation  VARCHAR(500) COMMENT '答案解析',
    score        INT          NOT NULL DEFAULT 20 COMMENT '每题分值',
    sort_no      INT          NOT NULL DEFAULT 0,
    enabled      TINYINT      NOT NULL DEFAULT 1,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_exam_sort (enabled, sort_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='外卖考试题库';

CREATE TABLE IF NOT EXISTS exam_record (
    id               BIGINT       NOT NULL,
    user_id          BIGINT       NOT NULL COMMENT '考生用户 id',
    answers_json     TEXT         NOT NULL COMMENT '提交答案快照 JSON',
    score            INT          NOT NULL COMMENT '总分',
    correct_count    INT          NOT NULL COMMENT '答对题数',
    total_count      INT          NOT NULL COMMENT '题目总数',
    unanswered_count INT          NOT NULL DEFAULT 0 COMMENT '未作答数',
    submitted_at     DATETIME     NOT NULL,
    created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_exam_user (user_id),
    KEY idx_exam_submitted (submitted_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='外卖考试成绩记录';

-- 固定 id + INSERT IGNORE：重复执行不会覆盖用户已产生的成绩，也不会重复插题
INSERT IGNORE INTO exam_question (id, type, stem, options_json, answer, explanation, score, sort_no, enabled) VALUES
(1, 'SINGLE', '平台配送订单默认由谁完成履约？', '[{"key":"A","text":"用户自行上门取货"},{"key":"B","text":"骑手配送到用户地址"},{"key":"C","text":"商家线下自提"},{"key":"D","text":"无需配送"}]', 'B', '平台配送订单由骑手取餐后送达用户填写的收货地址。', 20, 1, 1),
(2, 'SINGLE', '优惠券通常在哪个环节抵扣？', '[{"key":"A","text":"下单结算"},{"key":"B","text":"发表评价后"},{"key":"C","text":"确认收货后"},{"key":"D","text":"注册账号时"}]', 'A', '订单结算页会展示可用优惠并计算实付金额。', 20, 2, 1),
(3, 'SINGLE', '邀请有礼中，被邀请人完成哪个动作可触发注册奖励？', '[{"key":"A","text":"浏览首页"},{"key":"B","text":"注册成功"},{"key":"C","text":"收藏门店"},{"key":"D","text":"查看帮助"}]', 'B', '注册奖励在绑定邀请关系且注册成功后发放。', 20, 3, 1),
(4, 'SINGLE', '遇到订单退款问题时，优先使用哪个入口？', '[{"key":"A","text":"客服与帮助 / 在线客服"},{"key":"B","text":"朋友圈"},{"key":"C","text":"直接删除订单"},{"key":"D","text":"关闭应用"}]', 'A', '帮助中心可自助查询，在线客服可进一步人工处理。', 20, 4, 1),
(5, 'SINGLE', '到店自取订单在哪个动作后完成？', '[{"key":"A","text":"下单成功后立即完成"},{"key":"B","text":"商家接单后自动完成"},{"key":"C","text":"用户到店取餐并核销"},{"key":"D","text":"骑手送达前"}]', 'C', '到店自取由用户到店取餐并核销后完成。', 20, 5, 1);
