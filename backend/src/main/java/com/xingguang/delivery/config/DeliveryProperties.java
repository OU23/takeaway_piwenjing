package com.xingguang.delivery.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 业务开关（对应 SRS 1.5 的【保留】/【替换】/【取消】三分法与 9.3 安全要求）。
 * <p>生产环境必须关闭模拟支付与模拟短信（启动校验），避免"一键支付成功"误入正式环境。
 */
@Data
@Component
@ConfigurationProperties(prefix = "xingguang")
public class DeliveryProperties {

    /** 模拟支付通道总开关 */
    private boolean mockPayEnabled = true;

    /** 模拟短信开关 */
    private boolean mockSmsEnabled = true;

    /** 开发环境固定验证码 */
    private String mockSmsCode = "8888";

    private Alipay alipay = new Alipay();

    private DishImage dishImage = new DishImage();

    private Oss oss = new Oss();

    @Data
    public static class Alipay {
        /** 是否启用支付宝沙箱（个人可注册开放平台沙箱，SRS【保留】） */
        private boolean enabled = false;
        private String appId = "";
        private String gateway = "https://openapi-sandbox.dl.alipaydev.com/gateway.do";
        /**
         * 应用私钥（PKCS8、Base64 单行，密钥工具生成）。
         * 凭据治理与 MinIO 一致：走环境变量 XG_ALIPAY_APP_PRIVATE_KEY 注入，不入库不进仓库。
         */
        private String appPrivateKey = "";
        /** 支付宝公钥（开放平台沙箱页查看，用于异步回调 / 查询响应验签），XG_ALIPAY_PUBLIC_KEY */
        private String alipayPublicKey = "";
        /**
         * 异步通知地址：必须公网可访问（内网穿透），如 https://xxx.natapp.cc/api/v1/pay/notify/alipay。
         * 留空则不随支付请求下发 notify_url，改由收银台轮询 alipay.trade.query 兜底确认。
         */
        private String notifyUrl = "";
        /** 支付完成后浏览器回跳地址（前端收银台 /pay/:orderNo），留空则停在收银台 */
        private String returnUrl = "";

        /** 四项必填齐全才认为「已配置」，缺任一项自动回落占位模式。 */
        public boolean ready() {
            return enabled
                    && appId != null && !appId.isBlank()
                    && appPrivateKey != null && !appPrivateKey.isBlank()
                    && alipayPublicKey != null && !alipayPublicKey.isBlank();
        }
    }

    /**
     * 商品图片自动补全（演示工具，默认关闭）。
     * 图源、批量任务与重试参数全部走环境变量，不入库不进仓库。
     */
    @Data
    public static class DishImage {
        private boolean enabled = false;
        /** LOCAL_SEED / UNSPLASH / BING_DEMO */
        private String source = "LOCAL_SEED";
        private String unsplashAccessKey = "";
        /** BING_DEMO 必须显式开启，防止演示抓图被误当正式素材 */
        private boolean allowBingDemo = false;
        private int batchSize = 10;
        private int maxRetry = 3;
        private long requestDelayMs = 1200;
        private int minWidth = 400;
        private long maxBytes = 5 * 1024 * 1024;
        /** 匹配阈值，低于此分不塞图 */
        private double minScore = 0.45;

        public boolean available() {
            return enabled && switch (source == null ? "" : source.toUpperCase()) {
                case "LOCAL_SEED" -> true;
                case "UNSPLASH" -> unsplashAccessKey != null && !unsplashAccessKey.isBlank();
                case "BING_DEMO" -> allowBingDemo;
                default -> false;
            };
        }
    }

    /** MinIO 对象存储配置；AK/SK 建议通过环境变量 XG_OSS_ACCESS_KEY / XG_OSS_SECRET_KEY 注入。 */
    @Data
    public static class Oss {
        private boolean enabled = true;
        /** S3 API 地址，注意不是 9001 控制台 */
        private String endpoint = "http://192.168.35.120:9000";
        /** 桶公开读时的直链前缀；留空则一律返回临时签名 URL */
        private String publicBaseUrl = "";
        private String bucket = "xingguang-oss";
        private String accessKey = "";
        private String secretKey = "";
        private int presignExpirySeconds = 3600;
        private int maxSizeMb = 5;

        /** 四项必填齐全才认为可用，避免半配置导致启动失败。 */
        public boolean ready() {
            return enabled
                    && endpoint != null && !endpoint.isBlank()
                    && bucket != null && !bucket.isBlank()
                    && accessKey != null && !accessKey.isBlank()
                    && secretKey != null && !secretKey.isBlank();
        }
    }
}
