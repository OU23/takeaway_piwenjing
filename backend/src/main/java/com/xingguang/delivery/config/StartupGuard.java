package com.xingguang.delivery.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;

/**
 * 启动安全自检（SRS 9.3 / 审查报告 8.2「建立闸门」）。
 *
 * <p>把「演示可用」与「生产可用」的边界显式化——模拟支付、模拟短信、演示身份、
 * 默认密钥等演示开关在启动时逐项告警；<b>P0-2 加固</b>：当处于 prod 环境时，
 * 上述任一不安全配置将直接抛异常阻止启动（fail-fast），不再只是 warn。
 */
@Configuration
public class StartupGuard {

    private static final Logger log = LoggerFactory.getLogger(StartupGuard.class);
    private static final String DEFAULT_AUTH_SECRET = "xg-dev-secret-change-me-in-production";
    private static final String DEFAULT_PAY_SECRET = "xg-dev-pay-notify-secret";

    private final Environment env;

    public StartupGuard(Environment env) {
        this.env = env;
    }

    @Value("${xingguang.mock-pay-enabled:true}")
    private boolean mockPayEnabled;

    @Value("${xingguang.mock-sms-enabled:true}")
    private boolean mockSmsEnabled;

    @Value("${xingguang.auth.demo-identity-enabled:true}")
    private boolean demoIdentityEnabled;

    @Value("${xingguang.auth.secret:xg-dev-secret-change-me-in-production}")
    private String authSecret;

    @Value("${xingguang.pay.notify-secret:xg-dev-pay-notify-secret}")
    private String payNotifySecret;

    /** 是否生产环境：active profile 含 prod */
    private boolean isProd() {
        for (String p : env.getActiveProfiles()) {
            if (p != null && p.toLowerCase().contains("prod")) {
                return true;
            }
        }
        return false;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void check() {
        boolean prod = isProd();
        StringBuilder fatal = new StringBuilder();

        if (mockPayEnabled) {
            warnOrFatal(prod, fatal, "[安全自检] 模拟支付已开启：任何人可免支付完成订单，生产必须设为 false");
        }
        if (mockSmsEnabled) {
            warnOrFatal(prod, fatal, "[安全自检] 模拟短信已开启：验证码为固定值，生产必须设为 false");
        }
        if (demoIdentityEnabled) {
            warnOrFatal(prod, fatal, "[安全自检] 演示身份已开启：未携带令牌的请求将回落演示账号，生产必须设为 false");
        }
        if (DEFAULT_AUTH_SECRET.equals(authSecret)) {
            warnOrFatal(prod, fatal, "[安全自检] 令牌签名密钥仍为默认开发值，必须通过 XG_AUTH_SECRET 注入生产密钥");
        }
        if (DEFAULT_PAY_SECRET.equals(payNotifySecret)) {
            warnOrFatal(prod, fatal, "[安全自检] 支付回调验签密钥仍为默认开发值，必须通过 XG_PAY_NOTIFY_SECRET 注入");
        }

        if (fatal.length() > 0) {
            throw new IllegalStateException("生产环境安全自检未通过，拒绝启动：\n" + fatal);
        }
    }

    private void warnOrFatal(boolean prod, StringBuilder fatal, String msg) {
        if (prod) {
            log.error(msg);
            fatal.append(" - ").append(msg).append('\n');
        } else {
            log.warn(msg);
        }
    }
}
