-- 老库升级：骑手送达拍照凭证表（新库已由 schema.sql 包含，可重复执行）
CREATE TABLE IF NOT EXISTS order_delivery_proof (
    id          BIGINT       NOT NULL,
    order_id    BIGINT       NOT NULL,
    object_key  VARCHAR(255) NOT NULL COMMENT 'MinIO 对象键（proof/YYYYMM/UUID.jpg）',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_order (order_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='骑手送达拍照凭证';
