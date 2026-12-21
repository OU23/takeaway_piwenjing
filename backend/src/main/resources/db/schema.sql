-- =====================================================================
-- 数创星光外卖 · 原型数据库结构（单端下单链路）
-- 金额一律以「分」为单位存整数（SRS 9.7）
--
-- 注意：本脚本作用于「当前连接的数据库」，不硬编码库名。
-- 执行方式：mysql -uroot -p <db_name> < schema.sql
-- docker-compose 初始化时 MySQL 会自动 USE MYSQL_DATABASE 指定的库。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 商家
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS merchant;
CREATE TABLE merchant (
    id         BIGINT      NOT NULL COMMENT '主键',
    name       VARCHAR(64) NOT NULL COMMENT '商家名称',
    contact    VARCHAR(32)          COMMENT '联系人',
    phone      VARCHAR(20)          COMMENT '联系电话',
    commission_rate INT   NOT NULL DEFAULT 800 COMMENT '技术服务费万分比, 800=8%',
    status     TINYINT     NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
    deleted    TINYINT     NOT NULL DEFAULT 0,
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='商家';

-- ---------------------------------------------------------------------
-- 门店（含双履约配置：平台配送 / 到店自取）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS shop;
CREATE TABLE shop (
    id             BIGINT       NOT NULL,
    merchant_id    BIGINT       NOT NULL,
    name           VARCHAR(64)  NOT NULL,
    header_img     VARCHAR(255)          COMMENT '头图(渐变占位)',
    logo           VARCHAR(255),
    rating         DECIMAL(2, 1) NOT NULL DEFAULT 4.8,
    month_sales    INT          NOT NULL DEFAULT 0,
    address        VARCHAR(160),
    lat            DECIMAL(10, 6),
    lng            DECIMAL(10, 6),
    notice         VARCHAR(255),
    open_time      VARCHAR(8)   NOT NULL DEFAULT '09:00',
    close_time     VARCHAR(8)   NOT NULL DEFAULT '21:00',
    status         VARCHAR(16)  NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN营业 CLOSED打烊 REST休息',
    min_price      INT          NOT NULL DEFAULT 0 COMMENT '起送价(分)',
    delivery_fee   INT          NOT NULL DEFAULT 0 COMMENT '配送费(分)',
    pack_fee       INT          NOT NULL DEFAULT 0 COMMENT '打包费(分)/件',
    eta_minutes    INT          NOT NULL DEFAULT 30 COMMENT '预计送达分钟',
    pickup_enabled TINYINT      NOT NULL DEFAULT 1 COMMENT '是否支持到店自取',
    pickup_discount INT         NOT NULL DEFAULT 0 COMMENT '自取立减(分)',
    distance_km    DECIMAL(4, 1) NOT NULL DEFAULT 1.0 COMMENT '演示用距离',
    tags           VARCHAR(160)          COMMENT '活动标签(逗号分隔)',
    deleted        TINYINT      NOT NULL DEFAULT 0,
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_merchant (merchant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='门店';

-- ---------------------------------------------------------------------
-- 平台品类（首页金刚区）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS platform_category;
CREATE TABLE platform_category (
    id     BIGINT      NOT NULL,
    name   VARCHAR(32) NOT NULL,
    icon   VARCHAR(32)          COMMENT '图标标识',
    sort   INT         NOT NULL DEFAULT 0,
    status TINYINT     NOT NULL DEFAULT 1,
    deleted TINYINT    NOT NULL DEFAULT 0,
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='平台品类';

-- ---------------------------------------------------------------------
-- 店内商品分类
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS dish_category;
CREATE TABLE dish_category (
    id      BIGINT      NOT NULL,
    shop_id BIGINT      NOT NULL,
    name    VARCHAR(32) NOT NULL,
    sort    INT         NOT NULL DEFAULT 0,
    deleted TINYINT     NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_shop (shop_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='店内商品分类';

-- ---------------------------------------------------------------------
-- 商品 SPU
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS dish;
CREATE TABLE dish (
    id           BIGINT       NOT NULL,
    shop_id      BIGINT       NOT NULL,
    category_id  BIGINT       NOT NULL,
    name         VARCHAR(64)  NOT NULL,
    description  VARCHAR(255),
    image        VARCHAR(255),
    price        INT          NOT NULL COMMENT '单价(分)',
    origin_price INT                   COMMENT '划线价(分)',
    month_sales  INT          NOT NULL DEFAULT 0,
    stock        INT          NOT NULL DEFAULT 999,
    sold_out     TINYINT      NOT NULL DEFAULT 0 COMMENT '1已估清',
    status       VARCHAR(16)  NOT NULL DEFAULT 'ON_SALE' COMMENT 'ON_SALE上架 OFF_SHELF下架',
    tags         VARCHAR(64)           COMMENT '招牌/新品/热销',
    sort         INT          NOT NULL DEFAULT 0,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_shop_cat (shop_id, category_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='商品SPU';

-- ---------------------------------------------------------------------
-- 规格 / 加料（同一商品下按 group_name 分组）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS dish_spec;
CREATE TABLE dish_spec (
    id         BIGINT      NOT NULL,
    dish_id    BIGINT      NOT NULL,
    group_name VARCHAR(32) NOT NULL COMMENT '规格组名，如 杯型/辣度',
    name       VARCHAR(32) NOT NULL COMMENT '规格项名，如 大杯',
    price_delta INT        NOT NULL DEFAULT 0 COMMENT '加价(分)',
    type       VARCHAR(8)  NOT NULL DEFAULT 'SPEC' COMMENT 'SPEC规格 ADDON加料',
    is_default TINYINT     NOT NULL DEFAULT 0,
    sort       INT         NOT NULL DEFAULT 0,
    deleted    TINYINT     NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_dish (dish_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='商品规格/加料';

-- ---------------------------------------------------------------------
-- 购物车
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS cart_item;
CREATE TABLE cart_item (
    id         BIGINT       NOT NULL,
    user_id    BIGINT       NOT NULL,
    shop_id    BIGINT       NOT NULL,
    dish_id    BIGINT       NOT NULL,
    spec_ids   VARCHAR(160)          COMMENT '规格id,逗号分隔',
    spec_text  VARCHAR(160)          COMMENT '规格文本快照',
    unit_price INT          NOT NULL COMMENT '含规格加价的单价(分)',
    quantity   INT          NOT NULL DEFAULT 1,
    deleted    TINYINT      NOT NULL DEFAULT 0,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_user_shop (user_id, shop_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='购物车';

-- ---------------------------------------------------------------------
-- 用户
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS app_user;
CREATE TABLE app_user (
    id            BIGINT       NOT NULL,
    username      VARCHAR(32)  DEFAULT NULL COMMENT '登录账号，3-20 位字母数字下划线',
    email         VARCHAR(128) DEFAULT NULL COMMENT '邮箱，可登录',
    password_hash VARCHAR(255) DEFAULT NULL COMMENT 'PBKDF2 摘要，第三方登录为空',
    phone         VARCHAR(20)  DEFAULT NULL COMMENT '手机号，账号注册用户可为空',
    nickname      VARCHAR(32),
    avatar        VARCHAR(255),
    balance       INT          NOT NULL DEFAULT 0 COMMENT '钱包余额(分)',
    member_level  VARCHAR(16)  NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/SILVER/GOLD/PLATINUM/BLACKGOLD/BLACKDIAMOND',
    growth        INT          NOT NULL DEFAULT 0 COMMENT '成长值',
    deleted       TINYINT      NOT NULL DEFAULT 0,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_username (username),
    UNIQUE KEY uk_email (email),
    UNIQUE KEY uk_phone (phone)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='用户';

-- ---------------------------------------------------------------------
-- 收货地址
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS user_address;
CREATE TABLE user_address (
    id         BIGINT       NOT NULL,
    user_id    BIGINT       NOT NULL,
    contact    VARCHAR(32)  NOT NULL,
    phone      VARCHAR(20)  NOT NULL,
    detail     VARCHAR(200) NOT NULL,
    tag        VARCHAR(16)           COMMENT '家/公司/学校',
    is_default TINYINT      NOT NULL DEFAULT 0,
    deleted    TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='收货地址';

-- ---------------------------------------------------------------------
-- 订单
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS orders;
CREATE TABLE orders (
    id               BIGINT       NOT NULL,
    order_no         VARCHAR(32)  NOT NULL,
    user_id          BIGINT       NOT NULL,
    shop_id          BIGINT       NOT NULL,
    shop_name        VARCHAR(64)  NOT NULL,
    shop_header_img  VARCHAR(255),
    rider_id         BIGINT                DEFAULT NULL COMMENT '骑手id,自取单为空',
    fulfill_type     VARCHAR(16)  NOT NULL COMMENT 'DELIVERY平台配送 PICKUP到店自取',
    status           VARCHAR(24)  NOT NULL COMMENT '订单状态机，见 SRS 8.9',
    item_amount      INT          NOT NULL DEFAULT 0 COMMENT '商品小计(分)',
    pack_fee         INT          NOT NULL DEFAULT 0 COMMENT '打包费(分)',
    delivery_fee     INT          NOT NULL DEFAULT 0 COMMENT '配送费(分)，自取单为0',
    discount_amount  INT          NOT NULL DEFAULT 0 COMMENT '优惠合计(分)',
    pay_amount       INT          NOT NULL DEFAULT 0 COMMENT '实付(分)',
    receiver_name    VARCHAR(32),
    receiver_phone   VARCHAR(20),
    receiver_address VARCHAR(220),
    receiver_lat     DECIMAL(10,6)         COMMENT '收货地址纬度(地理编码缓存)',
    receiver_lng     DECIMAL(10,6)         COMMENT '收货地址经度(地理编码缓存)',
    pickup_code      VARCHAR(16)           COMMENT '取餐码(自取单)',
    remark           VARCHAR(255),
    promise_minutes  INT,
    cancel_reason    VARCHAR(128),
    created_at       DATETIME     NOT NULL,
    paid_at          DATETIME,
    finished_at      DATETIME,
    deleted          TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order_no (order_no),
    KEY idx_user_status (user_id, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='订单';

-- ---------------------------------------------------------------------
-- 订单明细
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS order_item;
CREATE TABLE order_item (
    id         BIGINT      NOT NULL,
    order_id   BIGINT      NOT NULL,
    order_no   VARCHAR(32) NOT NULL,
    dish_id    BIGINT      NOT NULL,
    dish_name  VARCHAR(64) NOT NULL,
    dish_image VARCHAR(255),
    spec_text  VARCHAR(160),
    unit_price INT         NOT NULL COMMENT '下单时单价(分)',
    quantity   INT         NOT NULL,
    amount     INT         NOT NULL COMMENT '小计(分)',
    deleted    TINYINT     NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_order (order_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='订单明细';

-- ---------------------------------------------------------------------
-- 订单状态流水
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS order_status_log;
CREATE TABLE order_status_log (
    id          BIGINT      NOT NULL,
    order_id    BIGINT      NOT NULL,
    order_no    VARCHAR(32) NOT NULL,
    from_status VARCHAR(24),
    to_status   VARCHAR(24) NOT NULL,
    operator    VARCHAR(32) NOT NULL DEFAULT 'SYSTEM',
    remark      VARCHAR(128),
    created_at  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_order (order_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='订单状态流水';

-- ---------------------------------------------------------------------
-- 支付单
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS payment;
CREATE TABLE payment (
    id         BIGINT      NOT NULL,
    pay_no     VARCHAR(32) NOT NULL,
    order_id   BIGINT      NOT NULL,
    order_no   VARCHAR(32) NOT NULL,
    channel    VARCHAR(24) NOT NULL COMMENT 'ALIPAY_SANDBOX/WECHAT_MOCK/BALANCE',
    amount     INT         NOT NULL,
    status     VARCHAR(16) NOT NULL DEFAULT 'WAIT' COMMENT 'WAIT/SUCCESS/FAIL/CLOSED/REFUNDED',
    trade_no   VARCHAR(64)          COMMENT '渠道交易号',
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    paid_at    DATETIME,
    refunded_at DATETIME             COMMENT '退款时间，仅 REFUNDED 有值',
    deleted    TINYINT     NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_pay_no (pay_no),
    -- P0-4：一单一支付单，防止并发 prepay 产生两条 SUCCESS 支付单
    UNIQUE KEY uk_order (order_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='支付单';

-- ---------------------------------------------------------------------
-- 幂等记录（下单/支付/核销必带 Idempotency-Key，SRS 9.6）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS idempotency_record;
CREATE TABLE idempotency_record (
    id         BIGINT      NOT NULL,
    idem_key   VARCHAR(80) NOT NULL,
    scene      VARCHAR(32) NOT NULL,
    result_ref VARCHAR(64),
    created_at DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_key_scene (idem_key, scene)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='幂等记录';

-- ---------------------------------------------------------------------
-- 骑手（SRS 1.4 骑手端 App）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS rider;
CREATE TABLE rider (
    id            BIGINT       NOT NULL,
    name          VARCHAR(32)  NOT NULL COMMENT '骑手姓名',
    phone         VARCHAR(20)  NOT NULL COMMENT '联系电话',
    avatar        VARCHAR(255)          COMMENT '头像(渐变占位)',
    status        VARCHAR(16)  NOT NULL DEFAULT 'OFFLINE' COMMENT 'ONLINE接单中 OFFLINE下班',
    rating        DECIMAL(2,1) NOT NULL DEFAULT 4.9 COMMENT '评分',
    vehicle       VARCHAR(32)  NOT NULL DEFAULT '电动车' COMMENT '配送工具',
    id_card       VARCHAR(24)           COMMENT '身份证号(脱敏存储,仅后台可见)',
    completed_count INT        NOT NULL DEFAULT 0 COMMENT '累计完成单量',
    balance       INT          NOT NULL DEFAULT 0 COMMENT '钱包余额(分),含已结算收入',
    deleted       TINYINT      NOT NULL DEFAULT 0,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_rider_phone (phone)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='骑手';

-- ---------------------------------------------------------------------
-- 骑手收入明细（每单结算：配送费佣金 + 平台补贴 - 罚款）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS rider_income;
CREATE TABLE rider_income (
    id            BIGINT       NOT NULL,
    rider_id      BIGINT       NOT NULL,
    order_id      BIGINT       NOT NULL,
    order_no      VARCHAR(32)  NOT NULL,
    shop_name     VARCHAR(64)  NOT NULL,
    base_fee      INT          NOT NULL DEFAULT 0 COMMENT '配送费佣金(分)',
    subsidy       INT          NOT NULL DEFAULT 0 COMMENT '平台补贴(分)',
    penalty       INT          NOT NULL DEFAULT 0 COMMENT '罚款(分),可为负扣减',
    income_amount INT          NOT NULL DEFAULT 0 COMMENT '实得收入(分)=base_fee+subsidy-penalty',
    settled       TINYINT      NOT NULL DEFAULT 0 COMMENT '1已结算 0待结算',
    settled_at    DATETIME              COMMENT '结算时间',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_rider (rider_id),
    KEY idx_order (order_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='骑手收入明细';

-- ---------------------------------------------------------------------
-- 骑手消息（系统 / 订单）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS rider_message;
CREATE TABLE rider_message (
    id           BIGINT       NOT NULL,
    rider_id     BIGINT       NOT NULL,
    type         VARCHAR(16)  NOT NULL DEFAULT 'SYSTEM' COMMENT 'SYSTEM系统 ORDER订单',
    title        VARCHAR(64)  NOT NULL,
    content      VARCHAR(255) NOT NULL,
    ref_order_no VARCHAR(32)           COMMENT '关联订单号',
    is_read      TINYINT      NOT NULL DEFAULT 0 COMMENT '1已读 0未读',
    deleted      TINYINT      NOT NULL DEFAULT 0,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_rider (rider_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='骑手消息';

-- ---------------------------------------------------------------------
-- 运营后台账号（RBAC，SRS 平台运营后台）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS admin_user;
CREATE TABLE admin_user (
    id           BIGINT       NOT NULL,
    username     VARCHAR(32)  NOT NULL COMMENT '登录账号',
    password     VARCHAR(64)  NOT NULL DEFAULT 'e10adc3949ba59abbe56e057f20f883e' COMMENT 'MD5(密码),默认 123456',
    name         VARCHAR(32)  NOT NULL COMMENT '姓名',
    role         VARCHAR(16)  NOT NULL COMMENT 'SUPER_ADMIN超级管理员 OPERATOR运营 CS客服',
    phone        VARCHAR(20),
    status       TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
    last_login   DATETIME,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_username (username)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='运营后台账号';

-- ---------------------------------------------------------------------
-- 商家端登录账号（按门店隔离：一个账号管理一家店，v1）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS merchant_user;
CREATE TABLE merchant_user (
    id           BIGINT       NOT NULL,
    merchant_id  BIGINT       NOT NULL COMMENT '关联 merchant.id',
    shop_id      BIGINT       NOT NULL COMMENT '该账号管理的门店',
    username     VARCHAR(32)  NOT NULL COMMENT '登录账号',
    password     VARCHAR(64)  NOT NULL DEFAULT 'e10adc3949ba59abbe56e057f20f883e' COMMENT 'MD5(密码),默认 123456',
    name         VARCHAR(32)  NOT NULL COMMENT '商家姓名/店长',
    phone        VARCHAR(20),
    status       TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
    last_login   DATETIME,
    deleted      TINYINT      NOT NULL DEFAULT 0,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_m_username (username),
    KEY idx_shop (shop_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='商家端账号';

-- ---------------------------------------------------------------------
-- 商家入驻申请（审核流）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS merchant_application;
CREATE TABLE merchant_application (
    id            BIGINT       NOT NULL,
    merchant_name VARCHAR(64)  NOT NULL COMMENT '申请商家名称',
    contact       VARCHAR(32)  NOT NULL COMMENT '联系人',
    phone         VARCHAR(20)  NOT NULL COMMENT '联系电话',
    category      VARCHAR(32)  NOT NULL COMMENT '经营品类',
    shop_name     VARCHAR(64)  NOT NULL COMMENT '申请门店名称',
    address       VARCHAR(160) NOT NULL COMMENT '门店地址',
    license_no    VARCHAR(64)           COMMENT '营业执照号',
    expect_commission INT      NOT NULL DEFAULT 800 COMMENT '期望技术服务费万分比',
    status        VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING待审核 APPROVED通过 REJECTED驳回',
    reject_reason VARCHAR(128)          COMMENT '驳回原因',
    reviewer_id   BIGINT                COMMENT '审核人 admin_user.id',
    reviewed_at   DATETIME              COMMENT '审核时间',
    deleted       TINYINT      NOT NULL DEFAULT 0,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='商家入驻申请';

-- ---------------------------------------------------------------------
-- 用户投诉（平台客诉）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS complaint;
CREATE TABLE complaint (
    id           BIGINT       NOT NULL,
    order_no     VARCHAR(32)           COMMENT '关联订单号',
    user_id      BIGINT       NOT NULL,
    user_name    VARCHAR(32),
    type         VARCHAR(16)  NOT NULL DEFAULT 'OTHER' COMMENT 'REFUND退款 DELAY超时 QUALITY质量 SERVICE服务 OTHER其他',
    level        VARCHAR(8)   NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL普通 URGENT紧急',
    content      VARCHAR(255) NOT NULL COMMENT '投诉内容',
    status       VARCHAR(16)  NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN待处理 HANDLING处理中 RESOLVED已解决 CLOSED已关闭',
    handler_id   BIGINT                COMMENT '处理人 admin_user.id',
    handle_note  VARCHAR(255),
    deleted      TINYINT      NOT NULL DEFAULT 0,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_order (order_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='用户投诉';

-- ---------------------------------------------------------------------
-- 订单评价（最小可用版：评分 + 文字 + 多图）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS review;
CREATE TABLE review (
    id         BIGINT       NOT NULL,
    order_id   BIGINT       NOT NULL,
    order_no   VARCHAR(40)  NOT NULL,
    user_id    BIGINT       NOT NULL,
    shop_id    BIGINT       NOT NULL,
    shop_name  VARCHAR(64)           COMMENT '门店名快照',
    rating     TINYINT      NOT NULL DEFAULT 5 COMMENT '评分1-5',
    content    VARCHAR(500)          COMMENT '评价文字',
    images     VARCHAR(1000)         COMMENT 'objectKey逗号分隔，最多9张',
    reply      VARCHAR(500)          COMMENT '商家回复',
    reply_at   DATETIME,
    deleted    TINYINT      NOT NULL DEFAULT 0,
    created_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_order (order_id),
    KEY idx_shop (shop_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='订单评价';

-- ---------------------------------------------------------------------
-- 用户偏好设置（SRS 9.11 设置模块）
-- 一行一用户，settings 存 JSON；键与取值范围双侧校验（前端
-- store/settings-schema.js + 后端 UserSettingService.ALLOWED）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS user_setting;
CREATE TABLE user_setting (
    user_id    BIGINT   NOT NULL COMMENT '用户 id（app_user.id），一对一',
    settings   TEXT     NOT NULL COMMENT '设置 JSON，仅包含用户改过默认值的键',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='用户偏好设置';
-- 骑手送达拍照凭证（SRS 4.5 / 送达留痕）
CREATE TABLE IF NOT EXISTS order_delivery_proof (
    id          BIGINT       NOT NULL,
    order_id    BIGINT       NOT NULL,
    object_key  VARCHAR(255) NOT NULL COMMENT 'MinIO 对象键（proof/YYYYMM/UUID.jpg）',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_order (order_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='骑手送达拍照凭证';

-- ---------------------------------------------------------------------
-- 用户收藏（SRS 5.2.9）：店铺与商品共用一张表，target_type 区分。
-- 唯一键保证同一对象只能收藏一次；名称/图片为快照，列表页无需回表。
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS user_favorite;
CREATE TABLE user_favorite (
    id          BIGINT       NOT NULL,
    user_id     BIGINT       NOT NULL COMMENT '用户 id（app_user.id）',
    target_type VARCHAR(16)  NOT NULL COMMENT 'SHOP 店铺 / DISH 商品',
    target_id   BIGINT       NOT NULL COMMENT '目标 id',
    target_name VARCHAR(128)          COMMENT '目标名称快照',
    target_img  VARCHAR(255)          COMMENT '目标图片 objectKey 快照',
    shop_id     BIGINT                COMMENT '商品所属门店',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_target (user_id, target_type, target_id),
    KEY idx_user_created (user_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='用户收藏';

-- ---------------------------------------------------------------------
-- 客服与帮助：帮助中心 FAQ（SRS 4.10）
-- 内容型表：category 分类 + question/answer；hot 标记热门，sort 控制同类顺序。
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS help_faq;
CREATE TABLE help_faq (
    id          BIGINT        NOT NULL,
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

-- ---------------------------------------------------------------------
-- 在线客服会话（SRS 4.10）：一个用户一条会话，客服在运营后台回复。
-- unread_admin / unread_user 分别记录两侧未读数，进入会话后清零。
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS cs_conversation;
CREATE TABLE cs_conversation (
    id              BIGINT       NOT NULL,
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

-- ---------------------------------------------------------------------
-- 客服消息：id 趋势递增，增量拉取用 afterId，避免轮询重复渲染。
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS cs_message;
CREATE TABLE cs_message (
    id              BIGINT       NOT NULL,
    conversation_id BIGINT       NOT NULL COMMENT '会话 id',
    sender_type     VARCHAR(8)   NOT NULL COMMENT 'USER 用户 / AGENT 客服 / SYSTEM 系统',
    sender_name     VARCHAR(32)           COMMENT '发送方名称快照',
    content         VARCHAR(500) NOT NULL,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_conv_id (conversation_id, id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='客服消息';

-- ---------------------------------------------------------------------
-- 邀请有礼（SRS 4.6）：一人一码 + 关系 + 可配置规则 + 奖励明细
-- 唯一键设计是防刷核心：
--   invite_code.uk_user     一个用户只有一个码
--   invite_relation.uk_invitee  一个用户只能被绑定一次（重复邀请无效）
--   invite_reward.uk_relation_rule_user  同一关系同一规则同一人只发一次
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS invite_code;
CREATE TABLE invite_code (
    id           BIGINT      NOT NULL,
    user_id      BIGINT      NOT NULL COMMENT '邀请人（app_user.id）',
    code         VARCHAR(12) NOT NULL COMMENT '邀请码，8 位大写字母数字（去除 I/O/0/1 易混淆字符）',
    invite_count INT         NOT NULL DEFAULT 0 COMMENT '累计成功邀请人数（冗余展示，以关系表为准）',
    created_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user (user_id),
    UNIQUE KEY uk_code (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='邀请码';

DROP TABLE IF EXISTS invite_relation;
CREATE TABLE invite_relation (
    id            BIGINT       NOT NULL,
    inviter_id    BIGINT       NOT NULL COMMENT '邀请人 app_user.id',
    invitee_id    BIGINT       NOT NULL COMMENT '被邀请人 app_user.id',
    invite_code   VARCHAR(12)  NOT NULL COMMENT '使用的邀请码快照',
    register_ip   VARCHAR(64)           COMMENT '注册来源 IP（风控留痕，后台可见）',
    bind_source   VARCHAR(16)  NOT NULL DEFAULT 'REGISTER' COMMENT 'REGISTER 注册时绑定 / MANUAL 注册后补绑',
    status        VARCHAR(16)  NOT NULL DEFAULT 'BOUND' COMMENT 'BOUND 已绑定 / REWARDED 已发奖 / REVOKED 已回退 / INVALID 无效',
    reward_at     DATETIME              COMMENT '奖励发放完成时间',
    revoke_at     DATETIME              COMMENT '违规回退时间',
    revoke_reason VARCHAR(128)          COMMENT '回退原因',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_invitee (invitee_id),
    KEY idx_inviter_created (inviter_id, created_at),
    KEY idx_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='邀请关系';

DROP TABLE IF EXISTS invite_rule;
CREATE TABLE invite_rule (
    id             BIGINT      NOT NULL,
    rule_key       VARCHAR(32) NOT NULL COMMENT 'REGISTER_REWARD 注册奖励 / FIRST_ORDER_REWARD 首单奖励',
    name           VARCHAR(64) NOT NULL,
    trigger_type   VARCHAR(16) NOT NULL COMMENT 'REGISTER 注册 / FIRST_ORDER 首单完成',
    inviter_reward INT         NOT NULL DEFAULT 0 COMMENT '邀请人奖励（分）',
    invitee_reward INT         NOT NULL DEFAULT 0 COMMENT '被邀请人奖励（分）',
    daily_limit    INT         NOT NULL DEFAULT 0 COMMENT '邀请人每日可获奖励次数，0=不限',
    total_limit    INT         NOT NULL DEFAULT 0 COMMENT '邀请人累计可获奖励次数，0=不限',
    enabled        TINYINT     NOT NULL DEFAULT 1,
    updated_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_rule_key (rule_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='邀请奖励规则';

DROP TABLE IF EXISTS invite_reward;
CREATE TABLE invite_reward (
    id             BIGINT       NOT NULL,
    relation_id    BIGINT       NOT NULL COMMENT '邀请关系 id',
    rule_key       VARCHAR(32)  NOT NULL,
    user_id        BIGINT       NOT NULL COMMENT '收款人 app_user.id',
    role           VARCHAR(8)   NOT NULL COMMENT 'INVITER 邀请人 / INVITEE 被邀请人',
    amount         INT          NOT NULL COMMENT '奖励金额（分）',
    status         VARCHAR(16)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING 待发放 / GRANTED 已发放 / FAILED 发放失败 / SKIPPED 超限跳过 / REVOKED 已回退',
    fail_reason    VARCHAR(128)          COMMENT '失败或跳过原因',
    grant_at       DATETIME              COMMENT '到账时间',
    revoked_amount INT                   COMMENT '实际扣回金额（分，余额不足时小于 amount）',
    revoke_at      DATETIME,
    revoke_reason  VARCHAR(128),
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_relation_rule_user (relation_id, rule_key, user_id),
    KEY idx_user_created (user_id, created_at),
    KEY idx_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='邀请奖励明细';

-- ---------------------------------------------------------------------
-- 第三方账号绑定（SRS 9.1 多方式登录）
-- 一把唯一键保证：同一平台账号只能绑一个本系统用户；
-- 同一用户在同一平台只能绑一个账号（换绑需先解绑）。
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS user_oauth;
CREATE TABLE user_oauth (
    id          BIGINT       NOT NULL,
    user_id     BIGINT       NOT NULL COMMENT '本系统用户 app_user.id',
    provider    VARCHAR(32)  NOT NULL COMMENT '平台标识：apibot / wechat / qq / mock',
    open_id     VARCHAR(128) NOT NULL COMMENT '平台用户唯一标识',
    union_id    VARCHAR(128)          COMMENT '平台跨应用唯一标识（部分平台提供）',
    nickname    VARCHAR(64)           COMMENT '平台昵称快照',
    avatar      VARCHAR(255)          COMMENT '平台头像快照',
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_provider_openid (provider, open_id),
    UNIQUE KEY uk_user_provider (user_id, provider),
    KEY idx_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='第三方账号绑定';

-- ---------------------------------------------------------------------
-- 邀请阶梯奖励（SRS 4.6 增强）：达到邀请人数门槛时额外奖励邀请人
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS invite_milestone;
CREATE TABLE invite_milestone (
    id          BIGINT       NOT NULL,
    threshold   INT          NOT NULL COMMENT '邀请人数门槛',
    name        VARCHAR(64)  NOT NULL COMMENT '如 邀请 3 人',
    reward      INT          NOT NULL COMMENT '达标奖励（分，仅邀请人）',
    enabled     TINYINT      NOT NULL DEFAULT 1,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_threshold (threshold)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT ='邀请阶梯配置';

DROP TABLE IF EXISTS invite_milestone_grant;
CREATE TABLE invite_milestone_grant (
    id            BIGINT       NOT NULL,
    user_id       BIGINT       NOT NULL COMMENT '达标邀请人',
    milestone_id  BIGINT       NOT NULL,
    threshold     INT          NOT NULL COMMENT '达标时的门槛快照',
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

-- =====================================================================
-- 外卖考试：题库与成绩记录
-- =====================================================================
DROP TABLE IF EXISTS exam_record;
CREATE TABLE exam_record (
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

DROP TABLE IF EXISTS exam_question;
CREATE TABLE exam_question (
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

INSERT INTO exam_question (id, type, stem, options_json, answer, explanation, score, sort_no, enabled) VALUES
(1, 'SINGLE', '平台配送订单默认由谁完成履约？', '[{"key":"A","text":"用户自行上门取货"},{"key":"B","text":"骑手配送到用户地址"},{"key":"C","text":"商家线下自提"},{"key":"D","text":"无需配送"}]', 'B', '平台配送订单由骑手取餐后送达用户填写的收货地址。', 20, 1, 1),
(2, 'SINGLE', '优惠券通常在哪个环节抵扣？', '[{"key":"A","text":"下单结算"},{"key":"B","text":"发表评价后"},{"key":"C","text":"确认收货后"},{"key":"D","text":"注册账号时"}]', 'A', '订单结算页会展示可用优惠并计算实付金额。', 20, 2, 1),
(3, 'SINGLE', '邀请有礼中，被邀请人完成哪个动作可触发注册奖励？', '[{"key":"A","text":"浏览首页"},{"key":"B","text":"注册成功"},{"key":"C","text":"收藏门店"},{"key":"D","text":"查看帮助"}]', 'B', '注册奖励在绑定邀请关系且注册成功后发放。', 20, 3, 1),
(4, 'SINGLE', '遇到订单退款问题时，优先使用哪个入口？', '[{"key":"A","text":"客服与帮助 / 在线客服"},{"key":"B","text":"朋友圈"},{"key":"C","text":"直接删除订单"},{"key":"D","text":"关闭应用"}]', 'A', '帮助中心可自助查询，在线客服可进一步人工处理。', 20, 4, 1),
(5, 'SINGLE', '到店自取订单在哪个动作后完成？', '[{"key":"A","text":"下单成功后立即完成"},{"key":"B","text":"商家接单后自动完成"},{"key":"C","text":"用户到店取餐并核销"},{"key":"D","text":"骑手送达前"}]', 'C', '到店自取由用户到店取餐并核销后完成。', 20, 5, 1);

-- 高频查询索引（与 migration-performance-indexes.sql 保持一致）
CREATE INDEX idx_dish_shop_sales ON dish (shop_id, sold_out, month_sales);
CREATE INDEX idx_orders_user_created ON orders (user_id, created_at);
CREATE INDEX idx_inviter_status ON invite_relation (inviter_id, status);
CREATE INDEX idx_conv_created ON cs_message (conversation_id, created_at);
