-- =====================================================================
-- 增量迁移：邀请有礼（SRS 4.6）
-- 适用于已跑过旧版 schema.sql 的库；全新库同样执行（IF NOT EXISTS）。
-- 只做加法，不删除既有数据。
--
-- 防刷设计（三把唯一键）：
--   1. invite_code.uk_user               一个用户只有一个邀请码，避免一人多码重复统计
--   2. invite_relation.uk_invitee        一个用户只能被绑定一次；第二个邀请码提交时
--                                        唯一键冲突，业务层捕获后返回「已绑定过」而不是报错
--   3. invite_reward.uk_relation_rule_user 同一关系 + 同一规则 + 同一收款人只发一次，
--                                        注册回调和首单回调重复触发都不会重复加钱
--
-- 状态机：
--   relation: BOUND → REWARDED（发奖成功）
--             BOUND / REWARDED → REVOKED（运营判定违规，扣回已发金额）
--   reward:   PENDING → GRANTED（到账）
--                      → FAILED（用户不存在等，可后台重试）
--                      → SKIPPED（触发邀请人日限/累计上限）
--             GRANTED → REVOKED（随关系回退，记录实际扣回金额）
-- =====================================================================

CREATE TABLE IF NOT EXISTS invite_code (
    id           BIGINT      NOT NULL COMMENT '主键',
    user_id      BIGINT      NOT NULL COMMENT '邀请人（app_user.id）',
    code         VARCHAR(12) NOT NULL COMMENT '邀请码，8 位大写字母数字（去除 I/O/0/1）',
    invite_count INT         NOT NULL DEFAULT 0 COMMENT '累计成功邀请人数（冗余展示）',
    created_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user (user_id),
    UNIQUE KEY uk_code (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='邀请码';

CREATE TABLE IF NOT EXISTS invite_relation (
    id            BIGINT       NOT NULL COMMENT '主键',
    inviter_id    BIGINT       NOT NULL COMMENT '邀请人 app_user.id',
    invitee_id    BIGINT       NOT NULL COMMENT '被邀请人 app_user.id',
    invite_code   VARCHAR(12)  NOT NULL COMMENT '使用的邀请码快照',
    bind_source   VARCHAR(16)  NOT NULL DEFAULT 'REGISTER' COMMENT 'REGISTER 注册时 / MANUAL 补绑',
    status        VARCHAR(16)  NOT NULL DEFAULT 'BOUND' COMMENT 'BOUND/REWARDED/REVOKED/INVALID',
    reward_at     DATETIME              COMMENT '奖励发放完成时间',
    revoke_at     DATETIME              COMMENT '违规回退时间',
    revoke_reason VARCHAR(128)          COMMENT '回退原因',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_invitee (invitee_id),
    KEY idx_inviter_created (inviter_id, created_at),
    KEY idx_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='邀请关系';

CREATE TABLE IF NOT EXISTS invite_rule (
    id             BIGINT      NOT NULL COMMENT '主键',
    rule_key       VARCHAR(32) NOT NULL COMMENT 'REGISTER_REWARD / FIRST_ORDER_REWARD',
    name           VARCHAR(64) NOT NULL,
    trigger_type   VARCHAR(16) NOT NULL COMMENT 'REGISTER / FIRST_ORDER',
    inviter_reward INT         NOT NULL DEFAULT 0 COMMENT '邀请人奖励（分）',
    invitee_reward INT         NOT NULL DEFAULT 0 COMMENT '被邀请人奖励（分）',
    daily_limit    INT         NOT NULL DEFAULT 0 COMMENT '邀请人每日上限次数，0=不限',
    total_limit    INT         NOT NULL DEFAULT 0 COMMENT '邀请人累计上限次数，0=不限',
    enabled        TINYINT     NOT NULL DEFAULT 1,
    updated_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_rule_key (rule_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='邀请奖励规则';

CREATE TABLE IF NOT EXISTS invite_reward (
    id             BIGINT       NOT NULL COMMENT '主键',
    relation_id    BIGINT       NOT NULL COMMENT '邀请关系 id',
    rule_key       VARCHAR(32)  NOT NULL,
    user_id        BIGINT       NOT NULL COMMENT '收款人 app_user.id',
    role           VARCHAR(8)   NOT NULL COMMENT 'INVITER / INVITEE',
    amount         INT          NOT NULL COMMENT '奖励金额（分）',
    status         VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/GRANTED/FAILED/SKIPPED/REVOKED',
    fail_reason    VARCHAR(128)          COMMENT '失败或跳过原因',
    grant_at       DATETIME              COMMENT '到账时间',
    revoked_amount INT                   COMMENT '实际扣回金额（分）',
    revoke_at      DATETIME,
    revoke_reason  VARCHAR(128),
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_relation_rule_user (relation_id, rule_key, user_id),
    KEY idx_user_created (user_id, created_at),
    KEY idx_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='邀请奖励明细';

-- ---------------------------------------------------------------------
-- 默认规则：注册即奖（本期主链路）+ 首单奖励（订单完成时触发）
-- 金额单位为分；daily_limit / total_limit 只限制「邀请人」侧发放次数。
-- ---------------------------------------------------------------------
INSERT IGNORE INTO invite_rule
    (id, rule_key, name, trigger_type, inviter_reward, invitee_reward, daily_limit, total_limit, enabled)
VALUES
    (1, 'REGISTER_REWARD',    '好友注册奖励', 'REGISTER',    500, 300, 10, 100, 1),
    (2, 'FIRST_ORDER_REWARD', '好友首单奖励', 'FIRST_ORDER', 300, 200, 5,  50,  1);
