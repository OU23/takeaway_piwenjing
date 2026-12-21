package com.xingguang.delivery.service;

import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.support.StateStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;

/**
 * 短信验证码。
 *
 * <p>短状态统一走 {@link StateStore}：开启 {@code xingguang.redis.enabled} 后由 Redis 共享，
 * 多实例与重启都不丢；关闭时回退单机内存，便于本地演示。
 *
 * <p>开发期打开 {@code xingguang.mock-sms-enabled} 时验证码固定为 {@code mock-sms-code}（默认 8888），
 * 并在接口响应里回传，方便前端直接联调。
 */
@Service
public class SmsCodeService {

    private static final Logger log = LoggerFactory.getLogger(SmsCodeService.class);

    private static final int TTL_SECONDS = 300;
    private static final int RESEND_SECONDS = 60;
    private static final int MAX_ATTEMPTS = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StateStore state;

    @Value("${xingguang.mock-sms-enabled:true}")
    private boolean mockEnabled;

    @Value("${xingguang.mock-sms-code:8888}")
    private String mockCode;

    public SmsCodeService(StateStore state) {
        this.state = state;
    }

    /** 发送结果；mock 模式下带上明文验证码供前端提示 */
    public record SendResult(int expireSeconds, int resendSeconds, String devCode) {
    }

    /** 同一手机号 60 秒内重复请求直接拒绝，避免被当作短信轰炸入口。 */
    public SendResult send(String phone) {
        long now = System.currentTimeMillis();
        String sentKey = "sms:sent:" + phone;
        if (state.get(sentKey) != null) {
            throw new BizException(11006, "发送过于频繁，请 " + RESEND_SECONDS + " 秒后再试");
        }

        String code = mockEnabled ? mockCode : randomCode();
        long expireAt = now + TTL_SECONDS * 1000L;
        state.set("sms:code:" + phone, code + "|0|" + expireAt, Duration.ofMillis(expireAt - now));
        state.set(sentKey, String.valueOf(now), Duration.ofSeconds(RESEND_SECONDS));

        if (mockEnabled) {
            log.info("[短信-模拟] {} -> {}", phone, code);
            return new SendResult(TTL_SECONDS, RESEND_SECONDS, code);
        }
        log.info("[短信] 已向 {} 发送验证码", maskPhone(phone));
        return new SendResult(TTL_SECONDS, RESEND_SECONDS, null);
    }

    /** 校验验证码；通过后立即作废，防止重放。 */
    public void verify(String phone, String code) {
        String key = "sms:code:" + phone;
        String raw = state.get(key);
        if (raw == null) {
            throw new BizException(11007, "验证码已失效，请重新获取");
        }
        String[] parts = raw.split("\\|", 3);
        if (parts.length != 3) {
            state.delete(key);
            throw new BizException(11007, "验证码已失效，请重新获取");
        }
        long expireAt = Long.parseLong(parts[2]);
        long now = System.currentTimeMillis();
        if (expireAt <= now) {
            state.delete(key);
            throw new BizException(11007, "验证码已过期，请重新获取");
        }
        int attempts = Integer.parseInt(parts[1]);
        if (attempts >= MAX_ATTEMPTS) {
            state.delete(key);
            throw new BizException(11008, "尝试次数过多，请重新获取验证码");
        }
        if (!parts[0].equals(code)) {
            attempts++;
            state.set(key, parts[0] + "|" + attempts + "|" + expireAt,
                    Duration.ofMillis(expireAt - System.currentTimeMillis()));
            int left = MAX_ATTEMPTS - attempts;
            throw new BizException(11009, left > 0 ? "验证码不正确，还可尝试 " + left + " 次" : "尝试次数过多，请重新获取验证码");
        }
        if (state.getAndDelete(key) == null) {
            throw new BizException(11007, "验证码已失效，请重新获取");
        }
    }

    private static String randomCode() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    private static String maskPhone(String phone) {
        return phone.length() < 7 ? phone : phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }
}
