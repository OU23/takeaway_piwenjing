-- =====================================================================
-- 增量迁移：第三方账号绑定（SRS 9.1 多方式登录）
-- 适用于已跑过旧版 schema.sql 的库；全新库同样执行（IF NOT EXISTS）。
--
-- 设计说明：
-- · 一把唯一键保证「平台账号 ↔ 本系统用户」一一对应：
--     uk_provider_openid  同一平台账号只能绑定一个用户，重复授权复用同一账号；
--     uk_user_provider    同一用户在同一平台只能绑一个账号，换绑需先解绑。
-- · 只存 openId / 昵称 / 头像快照，不存 token：第三方 token 由平台签发、
--   有效期短，落库只会变成过期垃圾，需要时重新走授权即可。
-- =====================================================================

CREATE TABLE IF NOT EXISTS user_oauth (
    id          BIGINT       NOT NULL COMMENT '主键',
    user_id     BIGINT       NOT NULL COMMENT '本系统用户 app_user.id',
    provider    VARCHAR(32)  NOT NULL COMMENT '平台标识：apibot / wechat / qq / mock',
    open_id     VARCHAR(128) NOT NULL COMMENT '平台用户唯一标识',
    union_id    VARCHAR(128)          COMMENT '平台跨应用唯一标识',
    nickname    VARCHAR(64)           COMMENT '平台昵称快照',
    avatar      VARCHAR(255)          COMMENT '平台头像快照',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_provider_openid (provider, open_id),
    UNIQUE KEY uk_user_provider (user_id, provider),
    KEY idx_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='第三方账号绑定';
