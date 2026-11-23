-- 商品图片自动补全：来源留痕与批量任务记录表
-- 幂等可重复执行；新库由本脚本建表，docker-compose 挂载 08-

CREATE TABLE IF NOT EXISTS dish_image_source (
    id          BIGINT       NOT NULL,
    dish_id     BIGINT       NOT NULL,
    object_key  VARCHAR(255) NOT NULL COMMENT 'MinIO 对象键',
    source_name VARCHAR(32)  NOT NULL COMMENT 'LOCAL_SEED / UNSPLASH / BING_DEMO',
    source_url  VARCHAR(512)          COMMENT '图片直链或 classpath 位置',
    source_page VARCHAR(512)          COMMENT '作者页 / 搜索结果页',
    author      VARCHAR(128)          COMMENT '作者',
    license     VARCHAR(64)           COMMENT '许可',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_dish (dish_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='商品图片来源与授权留痕';

CREATE TABLE IF NOT EXISTS dish_image_job (
    id           BIGINT       NOT NULL,
    source       VARCHAR(32)  NOT NULL,
    status       VARCHAR(16)  NOT NULL DEFAULT 'RUNNING' COMMENT 'RUNNING / DONE / CANCELED / FAILED',
    total        INT          NOT NULL DEFAULT 0,
    done         INT          NOT NULL DEFAULT 0,
    success      INT          NOT NULL DEFAULT 0,
    failed       INT          NOT NULL DEFAULT 0,
    skipped      INT          NOT NULL DEFAULT 0,
    dry_run      TINYINT      NOT NULL DEFAULT 0,
    errors       TEXT                  COMMENT '失败明细 JSON',
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at  DATETIME     NULL,
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='商品图片批量补全任务';
