-- =====================================================================
-- 增量迁移：客服与帮助（SRS 4.10）
-- 适用于已经跑过旧版 schema.sql 的库；全新库同样执行本脚本（IF NOT EXISTS）。
-- 只做加法，不删除既有数据。
--
-- 设计说明：
-- · help_faq 是内容型表，category 控制分类、hot 标记热门、sort 控制同类顺序；
--   seed 用固定 id + INSERT IGNORE，重复执行不会产生重复数据，也不会覆盖运营改过的内容。
-- · cs_conversation 一个用户一条会话（uk_user），客服在运营后台查看与回复；
--   last_message/last_sender/last_message_at 冗余在会话上，会话列表无需回表消息表。
-- · cs_message 用 id 递增做增量游标（afterId），轮询只取新消息，避免整段重渲染。
-- · 未读数分两侧统计：unread_admin 供后台红点，unread_user 供用户端提示。
-- =====================================================================

CREATE TABLE IF NOT EXISTS help_faq (
    id          BIGINT        NOT NULL COMMENT '主键',
    category    VARCHAR(16)   NOT NULL DEFAULT 'OTHER' COMMENT 'DELIVERY配送 REFUND退款 ORDER订单 ACCOUNT账号 PROMO优惠 OTHER其他',
    question    VARCHAR(120)  NOT NULL COMMENT '问题',
    answer      VARCHAR(1000) NOT NULL COMMENT '答案',
    hot         TINYINT       NOT NULL DEFAULT 0 COMMENT '1 热门',
    sort        INT           NOT NULL DEFAULT 0 COMMENT '同分类内排序，小在前',
    deleted     TINYINT       NOT NULL DEFAULT 0,
    created_at  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_category_sort (category, sort)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='帮助中心 FAQ';

CREATE TABLE IF NOT EXISTS cs_conversation (
    id              BIGINT       NOT NULL COMMENT '主键',
    user_id         BIGINT       NOT NULL COMMENT '用户 id（app_user.id）',
    user_name       VARCHAR(32)           COMMENT '用户昵称快照',
    status          VARCHAR(16)  NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN 进行中 / CLOSED 已结束',
    last_message    VARCHAR(255)          COMMENT '最后一条消息摘要',
    last_sender     VARCHAR(8)            COMMENT '最后一条发送方 USER/AGENT/SYSTEM',
    last_message_at DATETIME              COMMENT '最后消息时间，用于会话列表排序',
    unread_admin    INT          NOT NULL DEFAULT 0 COMMENT '客服未读数',
    unread_user     INT          NOT NULL DEFAULT 0 COMMENT '用户未读数',
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user (user_id),
    KEY idx_last (last_message_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='在线客服会话';

CREATE TABLE IF NOT EXISTS cs_message (
    id              BIGINT       NOT NULL COMMENT '主键（雪花，趋势递增）',
    conversation_id BIGINT       NOT NULL COMMENT '会话 id',
    sender_type     VARCHAR(8)   NOT NULL COMMENT 'USER 用户 / AGENT 客服 / SYSTEM 系统',
    sender_name     VARCHAR(32)           COMMENT '发送方名称快照',
    content         VARCHAR(500) NOT NULL,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_conv_id (conversation_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='客服消息';

-- ---------------------------------------------------------------------
-- FAQ 种子：16 条真实场景问答，覆盖配送/退款/订单/账号/优惠/其他。
-- 固定 id + INSERT IGNORE：重复执行安全，且不会覆盖运营后续修改。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO help_faq (id, category, question, answer, hot, sort) VALUES
(1,  'DELIVERY', '订单一般多久能送到？',
 '3 公里内预计 30 分钟左右，高峰期（11:30-13:00、17:30-19:30）约 40-50 分钟。下单后可在「订单详情」查看骑手实时位置与预计送达时间。', 1, 10),
(2,  'DELIVERY', '可以修改配送地址吗？',
 '骑手接单前，在「订单详情 → 修改地址」可直接修改；骑手接单后请联系骑手协商，跨区或距离明显变化可能产生配送费差额。', 0, 20),
(3,  'DELIVERY', '骑手很久没送到怎么办？',
 '先在「订单详情」查看骑手位置和预计时间。若超过预计时间 15 分钟仍未送达，可在「客服与帮助 → 意见反馈」选择「配送超时」提交，平台核实后按超时规则补偿。', 0, 30),
(4,  'DELIVERY', '怎么联系骑手？',
 '订单详情页点骑手头像旁的「电话」按钮即可拨号。号码为平台隐私号，订单完成后自动失效，请勿私下交易。', 0, 40),
(5,  'REFUND', '如何申请退款？',
 '进入「订单详情 → 申请退款」，选择原因并提交。商家未接单时秒退；已接单需商家确认，最长 24 小时未处理系统会自动同意。', 1, 10),
(6,  'REFUND', '退款多久到账？',
 '原路退回：余额支付即时到账；支付宝、微信 1-3 个工作日；银行卡 3-7 个工作日。可在「订单详情 → 退款进度」查看实时状态。', 0, 20),
(7,  'REFUND', '餐品撒漏或少了怎么办？',
 '先拍照留证，再在订单详情提交售后并选择「质量问题」。平台核实后按影响程度退款或补偿，通常 2 小时内处理完成。', 0, 30),
(8,  'REFUND', '超时太久可以取消订单吗？',
 '可以。订单详情 → 取消订单 → 选择「配送超时」，已支付金额原路退回；若商家已出餐，可能扣除已产生的餐品费用。', 0, 40),
(9,  'ORDER', '如何取消订单？',
 '商家接单前可直接取消并秒退款；接单后取消需商家同意。已出餐订单可能扣除餐品费用，请在取消前确认。', 1, 10),
(10, 'ORDER', '订单显示已完成但没收到？',
 '先联系骑手确认送达位置；无法解决请在「客服与帮助 → 意见反馈」提交，选择「其他」并填写订单号，平台 2 小时内介入。', 0, 20),
(11, 'ORDER', '可以修改订单备注吗？',
 '商家接单前可在订单详情补充备注；接单后建议直接通过订单页联系商家沟通，避免备注未同步导致做错餐。', 0, 30),
(12, 'ACCOUNT', '如何修改绑定手机号？',
 '「我的 → 设置 → 账号与安全」，验证原手机号后即可更换。原手机号不可用时，请通过在线客服提交身份验证材料。', 0, 10),
(13, 'ACCOUNT', '忘记密码怎么办？',
 '登录页选择「密码登录 → 忘记密码」，用绑定手机号接收验证码后重置。连续 5 次输错会锁定 15 分钟。', 0, 20),
(14, 'PROMO', '优惠券为什么用不了？',
 '请检查门槛金额、适用门店与品类、有效期，以及是否可叠加。下单页会自动筛选可用券，不可用的券会标注具体原因。', 1, 10),
(15, 'PROMO', '会员成长值怎么计算？',
 '每消费 1 元累计 1 点成长值，退款部分同步扣减；成长值决定会员等级，等级有效期 12 个月，到期按近 12 个月成长值重新评定。', 0, 20),
(16, 'OTHER', '如何开发票？',
 '订单完成后 30 天内，在「订单详情 → 申请发票」填写抬头与邮箱，电子发票 24 小时内发送；超期可联系在线客服补开。', 0, 10);
