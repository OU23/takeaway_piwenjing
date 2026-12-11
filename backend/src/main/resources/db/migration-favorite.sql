-- =====================================================================
-- 增量迁移：用户收藏（SRS 5.2.9）
-- 适用于已经跑过旧版 schema.sql 的库；全新库同样执行本脚本（IF NOT EXISTS）。
-- 只做加法，不删除既有数据。
--
-- 设计说明：
-- · 店铺与商品共用一张表，用 target_type(SHOP/DISH) + target_id 区分，
--   避免两张结构几乎相同的表；唯一键 uk_user_target 保证同一对象只能收藏一次，
--   切换收藏时的并发重复请求由数据库唯一键兜底。
-- · 冗余存目标名称快照，列表页无需回表关联 shop/dish；图片只存 objectKey，
--   展示地址由后端按 publicBaseUrl 动态拼接，与既有图片链路一致。
-- · deleted 保留软删除列，与既有实体风格一致；取消收藏改为物理删除，
--   避免同一 (user, target) 再次收藏时被唯一键挡住。
-- =====================================================================

CREATE TABLE IF NOT EXISTS user_favorite (
    id          BIGINT       NOT NULL COMMENT '主键',
    user_id     BIGINT       NOT NULL COMMENT '用户 id（app_user.id）',
    target_type VARCHAR(16)  NOT NULL COMMENT '收藏类型：SHOP 店铺 / DISH 商品',
    target_id   BIGINT       NOT NULL COMMENT '目标 id',
    target_name VARCHAR(128)          COMMENT '目标名称快照',
    target_img  VARCHAR(255)          COMMENT '目标图片 objectKey 快照',
    shop_id     BIGINT                COMMENT '商品所属门店（店铺收藏时为自身）',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_target (user_id, target_type, target_id),
    KEY idx_user_created (user_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='用户收藏';
