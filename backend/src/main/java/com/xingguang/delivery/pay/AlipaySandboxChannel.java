package com.xingguang.delivery.pay;

import com.xingguang.delivery.common.PayChannel;
import com.xingguang.delivery.config.DeliveryProperties;
import com.xingguang.delivery.domain.AmountCalculator;
import com.xingguang.delivery.entity.Orders;
import com.xingguang.delivery.entity.Payment;
import com.xingguang.delivery.vo.PrepayVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * 支付宝沙箱渠道（SRS 1.5【保留】：个人可注册开放平台并使用沙箱环境）。
 *
 * <p>网关：{@code https://openapi-sandbox.dl.alipaydev.com/gateway.do}
 *
 * <p>两种运行模式，由「APPID + 应用私钥 + 支付宝公钥」四项是否齐备自动切换：
 * <ul>
 *   <li><b>真实沙箱模式</b>：{@code alipay.trade.page.pay} 组参并 RSA2 签名，
 *       返回带签名的网关 GET 地址，浏览器跳转沙箱收银台；异步通知走
 *       {@code /api/v1/pay/notify/alipay}（RSA2 验签），收银台另以
 *       {@code alipay.trade.query} 轮询兜底（内网穿透不可用也能闭环）。</li>
 *   <li><b>沙箱占位模式</b>：未配置密钥时，仍生成真实格式的网关参数，
 *       由 {@code /api/v1/pay/notify}（HMAC 头验签）模拟异步通知完成闭环，
 *       用于本地演示。</li>
 * </ul>
 */
@Component
public class AlipaySandboxChannel implements PaymentChannel {

    private static final Logger log = LoggerFactory.getLogger(AlipaySandboxChannel.class);

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final DeliveryProperties props;

    public AlipaySandboxChannel(DeliveryProperties props) {
        this.props = props;
    }

    @Override
    public PayChannel code() {
        return PayChannel.ALIPAY_SANDBOX;
    }

    /** 是否已完成沙箱配置（enabled + APPID + 应用私钥 + 支付宝公钥） */
    public boolean configured() {
        return props.getAlipay().ready();
    }

    @Override
    public boolean available() {
        // B-11：未配置沙箱且模拟支付关闭时不可用，避免返回一个永远不会有回调的跳转链接
        return configured() || (mock() && props.isMockPayEnabled());
    }

    @Override
    public boolean mock() {
        // 未配置沙箱密钥时走占位模式：接口形态一致，仅"调起"环节由本地模拟
        return !configured();
    }

    @Override
    public String remark() {
        return configured()
                ? "支付宝沙箱（APPID: " + props.getAlipay().getAppId() + "），RSA2 签名 + 回调验签 + 轮询兜底"
                : "支付宝沙箱未配置密钥 → 以沙箱占位模式运行，可随时填入沙箱 APPID/密钥切换真实调起";
    }

    @Override
    public PrepayVO prepay(Payment payment, Orders order) {
        PrepayVO vo = new PrepayVO();
        vo.setPayNo(payment.getPayNo());
        vo.setOrderNo(order.getOrderNo());
        vo.setChannel(code().name());
        vo.setChannelLabel(code().getLabel());
        vo.setAmount(payment.getAmount());
        vo.setMock(mock());
        vo.setStatus(payment.getStatus());

        vo.setPayUrl(configured()
                ? buildSignedPayUrl(payment, order)
                : buildPlaceholderPayUrl(payment, order));

        log.info("[支付宝沙箱] 生成支付参数 payNo={} amount={}分 mode={}",
                payment.getPayNo(), payment.getAmount(), configured() ? "REAL_SANDBOX" : "PLACEHOLDER");
        return vo;
    }

    /**
     * 真实沙箱模式：alipay.trade.page.pay 全参数 RSA2 签名，返回可直达收银台的 GET 地址。
     * 金额用元字符串（两位小数），out_trade_no 用支付单号（回调按它反查支付单）。
     */
    private String buildSignedPayUrl(Payment payment, Orders order) {
        DeliveryProperties.Alipay cfg = props.getAlipay();

        Map<String, String> biz = new LinkedHashMap<>();
        biz.put("out_trade_no", payment.getPayNo());
        biz.put("total_amount", AmountCalculator.yuan(payment.getAmount()));
        biz.put("subject", "数创星光外卖-" + order.getOrderNo());
        biz.put("product_code", "FAST_INSTANT_TRADE_PAY");

        Map<String, String> params = new TreeMap<>();
        params.put("app_id", cfg.getAppId());
        params.put("method", "alipay.trade.page.pay");
        params.put("format", "json");
        params.put("charset", "utf-8");
        params.put("sign_type", "RSA2");
        params.put("timestamp", LocalDateTime.now().format(TS));
        params.put("version", "1.0");
        if (cfg.getNotifyUrl() != null && !cfg.getNotifyUrl().isBlank()) {
            params.put("notify_url", cfg.getNotifyUrl());
        }
        if (cfg.getReturnUrl() != null && !cfg.getReturnUrl().isBlank()) {
            params.put("return_url", cfg.getReturnUrl());
        }
        params.put("biz_content", toJson(biz));

        params.put("sign", AlipaySigner.sign(params, cfg.getAppPrivateKey()));

        StringBuilder url = new StringBuilder(cfg.getGateway()).append('?');
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (url.charAt(url.length() - 1) != '?') {
                url.append('&');
            }
            url.append(e.getKey()).append('=')
                    .append(URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8));
        }
        return url.toString();
    }

    /** 占位模式：保留真实参数形态（无签名），由 /pay/notify 的 HMAC 回调完成闭环 */
    private String buildPlaceholderPayUrl(Payment payment, Orders order) {
        return props.getAlipay().getGateway()
                + "?method=alipay.trade.page.pay"
                + "&out_trade_no=" + payment.getPayNo()
                + "&total_amount=" + AmountCalculator.yuan(payment.getAmount())
                + "&subject=" + "数创星光外卖-" + order.getOrderNo();
    }

    @Override
    public void onPaySuccess(Payment payment, Orders order) {
        // 真实场景：此处校验支付宝异步通知签名、核对 total_amount、写对账流水（SRS 9.3）
        log.info("[支付宝沙箱] 支付成功回调确认 payNo={} tradeNo={}", payment.getPayNo(), payment.getTradeNo());
    }

    /** 极简 JSON 组装：值均为受控内容（单号/金额/固定前缀），无需转义处理 */
    private String toJson(Map<String, String> biz) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> e : biz.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(e.getKey()).append("\":\"").append(e.getValue()).append('"');
        }
        return sb.append('}').toString();
    }
}
