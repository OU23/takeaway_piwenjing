-- =====================================================================
-- 增量迁移：邀请阶梯奖励（SRS 4.6 增强）
-- 适用于已跑过 migration-invite*.sql 的库；全新库 schema.sql 已含两表。
-- 只做加法，幂等可重复执行。
-- =====================================================================

CREATE TABLE IF NOT EXISTS invite_milestone (
    id          BIGINT       NOT NULL COMMENT '主键',
    threshold   INT          NOT NULL COMMENT '邀请人数门槛',
    name        VARCHAR(64)  NOT NULL COMMENT '如 邀请 3 人',
    reward      INT          NOT NULL COMMENT '达标奖励（分，仅邀请人）',
    enabled     TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_threshold (threshold)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='邀请阶梯配置';

CREATE TABLE IF NOT EXISTS invite_milestone_grant (
    id            BIGINT       NOT NULL COMMENT '主键',
    user_id       BIGINT       NOT NULL COMMENT '达标邀请人',
    milestone_id  BIGINT       NOT NULL COMMENT '命中的阶梯',
    threshold     INT          NOT NULL COMMENT '达标时门槛快照',
    amount        INT          NOT NULL COMMENT '发放金额（分）',
    status        VARCHAR(16)  NOT NULL DEFAULT 'GRANTED' COMMENT 'GRANTED / REVOKED',
    granted_at    DATETIME,
    revoked_at    DATETIME,
    revoke_reason VARCHAR(128),
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_milestone (user_id, milestone_id),
    KEY idx_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='邀请阶梯发放记录';

-- 默认阶梯：3 人 ¥10 / 10 人 ¥30 / 30 人 ¥100
INSERT IGNORE INTO invite_milestone (id, threshold, name, reward, enabled) VALUES
    (1, 3,  '邀请 3 人',  1000, 1),
    (2, 10, '邀请 10 人', 3000, 1),
    (3, 30, '邀请 30 人', 10000, 1);
