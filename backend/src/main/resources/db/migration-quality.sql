-- ---------------------------------------------------------------------
-- 堂食品质档案（品质堂食频道的数据来源）
--   1) shop_quality      门店品质主档：食安等级 / 检查信息 / 三项评分 / 承诺
--   2) shop_trace        食材溯源明细
--   3) shop_quality_log  顾客品质反馈与改进跟踪
-- 仅新增表，不修改既有表结构，可与现有库平滑共存。
-- ---------------------------------------------------------------------

DROP TABLE IF EXISTS shop_quality;
CREATE TABLE shop_quality (
    shop_id        BIGINT       NOT NULL COMMENT '门店 id',
    grade          VARCHAR(2)   NOT NULL DEFAULT 'B' COMMENT '食安等级：A/B/C',
    inspect_org    VARCHAR(64)           COMMENT '最近一次检查机构',
    inspect_date   DATE                  COMMENT '最近一次检查日期',
    hygiene_score  DECIMAL(2, 1)         COMMENT '卫生评分 0-5',
    env_score      DECIMAL(2, 1)         COMMENT '环境评分 0-5',
    service_score  DECIMAL(2, 1)         COMMENT '服务评分 0-5',
    promise        VARCHAR(255)          COMMENT '品质承诺文案',
    certified      TINYINT      NOT NULL DEFAULT 0 COMMENT '是否通过品质堂食认证：1 是 0 否',
    updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (shop_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='堂食品质档案';

DROP TABLE IF EXISTS shop_trace;
CREATE TABLE shop_trace (
    id         BIGINT      NOT NULL,
    shop_id    BIGINT      NOT NULL,
    ingredient VARCHAR(64) NOT NULL COMMENT '食材名称',
    origin     VARCHAR(64)          COMMENT '产地',
    supplier   VARCHAR(64)          COMMENT '供应商',
    verified   TINYINT     NOT NULL DEFAULT 1 COMMENT '是否可核验：1 是 0 否',
    sort       INT         NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_shop (shop_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='食材溯源';

DROP TABLE IF EXISTS shop_quality_log;
CREATE TABLE shop_quality_log (
    id         BIGINT       NOT NULL,
    shop_id    BIGINT       NOT NULL,
    feedback   VARCHAR(255) NOT NULL COMMENT '顾客反馈摘要',
    action     VARCHAR(255)          COMMENT '改进措施',
    status     VARCHAR(16)  NOT NULL DEFAULT 'DONE' COMMENT 'DONE 已改善 / DOING 跟进中',
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_shop (shop_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='品质改进跟踪';

-- ---------------------------------------------------------------------
-- 演示数据：仅覆盖「品质堂食」频道门店 101 / 102 / 105 / 106
-- ---------------------------------------------------------------------
INSERT INTO shop_quality (shop_id, grade, inspect_org, inspect_date, hygiene_score, env_score, service_score, promise, certified) VALUES
(101, 'A', '滨海新区市场监督管理局', '2026-10-18', 4.9, 4.7, 4.8, '明厨亮灶，菜品现炒现做；口味不满意可无条件重做', 1),
(102, 'A', '滨海新区市场监督管理局', '2026-10-22', 4.8, 4.9, 4.8, '每日冷链直配，沙拉现点现拌，食材当餐用完', 1),
(105, 'B', '滨海新区市场监督管理局', '2026-09-30', 4.6, 4.8, 4.7, '鲜花每日到店，支持到店自取与现场挑选', 1),
(106, 'A', '滨海新区市场监督管理局', '2026-11-02', 4.9, 4.6, 4.8, '鲜奶现煮，茶汤 4 小时未用完即废弃', 1);

INSERT INTO shop_trace (id, shop_id, ingredient, origin, supplier, verified, sort) VALUES
(9001, 101, '散养土鸡', '山东潍坊', '潍坊绿源禽业合作社', 1, 1),
(9002, 101, '汉源花椒', '四川汉源', '汉源县花椒种植基地', 1, 2),
(9003, 101, '非转基因菜籽油', '四川德阳', '德阳粮油供应链', 1, 3),
(9011, 102, '鸡胸肉', '山东诸城', '诸城冷链食品', 1, 1),
(9012, 102, '牛油果', '墨西哥（进口）', '上海口岸直采', 0, 2),
(9013, 102, '生菜', '天津武清', '武清蔬菜基地', 1, 3),
(9014, 102, '小番茄', '山东寿光', '寿光果蔬合作社', 1, 4),
(9021, 105, '玫瑰鲜切花', '云南昆明', '斗南花卉市场', 1, 1),
(9022, 105, '包装耗材', '河北廊坊', '廊坊包装制品厂', 1, 2),
(9031, 106, '生鲜牛乳', '内蒙古呼和浩特', '伊利乳业', 1, 1),
(9032, 106, '安溪铁观音', '福建安溪', '安溪茶厂', 1, 2),
(9033, 106, '木薯珍珠', '台湾', '统一食品供应链', 0, 3);

INSERT INTO shop_quality_log (id, shop_id, feedback, action, status, created_at) VALUES
(9101, 101, '有顾客反馈辣子鸡偏咸', '后厨调整标准化用盐量，出餐前由厨师长试味', 'DONE', '2026-10-26 10:20:00'),
(9102, 101, '高峰期出餐偏慢', '增加一名灶台炒制人员，高峰期预制副菜', 'DOING', '2026-11-05 18:40:00'),
(9111, 102, '部分顾客觉得沙拉酱偏多', '酱料改为单独分装，由顾客按口味添加', 'DONE', '2026-10-28 12:10:00'),
(9121, 105, '花束外包装偶有折损', '更换加厚包装箱并增加内衬', 'DONE', '2026-10-12 15:30:00'),
(9131, 106, '顾客反馈珍珠偏硬', '调整煮制时间由 40 分钟延长至 55 分钟', 'DONE', '2026-11-03 09:15:00'),
(9132, 106, '冰量偏多影响口感', '默认少冰，下单页提供冰量选项', 'DOING', '2026-11-08 16:00:00');
