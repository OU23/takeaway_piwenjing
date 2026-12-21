package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.entity.AppUser;
import com.xingguang.delivery.mapper.AppUserMapper;
import com.xingguang.delivery.support.PasswordCodec;
import com.xingguang.delivery.support.StateStore;
import com.xingguang.delivery.vo.RecoverVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

/**
 * 找回账号 / 重置密码（SRS 9.2）。
 *
 * <p>链路：手机号 + 短信验证码 → 返回脱敏账号 → 一次性 ticket → 设置新密码。
 *
 * <p>三个约束：
 * <ul>
 *   <li>验证码必须先校验再查账号：否则可以拿未注册号码无限探测；
 *       校验通过即作废，无法复用；</li>
 *   <li>账号信息全部脱敏，避免拿到验证码就得到完整账号；</li>
 *   <li>ticket 5 分钟有效且一次性，防止「验一次码、反复改密码」。</li>
 * </ul>
 */
@Service
public class RecoverService {

    private static final Logger log = LoggerFactory.getLogger(RecoverService.class);
    private static final int TICKET_TTL_SECONDS = 300;
    private static final Pattern PHONE = Pattern.compile("^1[3-9]\\d{9}$");

    private final AppUserMapper userMapper;
    private final SmsCodeService smsCodeService;
    private final StateStore state;

    @Value("${xingguang.auth.secret:xg-dev-secret-change-me-in-production}")
    private String secret;

    public RecoverService(AppUserMapper userMapper, SmsCodeService smsCodeService, StateStore state) {
        this.userMapper = userMapper;
        this.smsCodeService = smsCodeService;
        this.state = state;
    }

    /**
     * 用手机号 + 验证码找回账号。
     *
     * <p>先校验验证码（会消费掉），再查账号：未注册的号码也必须付出一次验证码成本，
     * 避免被用来批量探测哪些手机号注册过。
     */
    public RecoverVO lookup(String phone, String code) {
        String tel = phone == null ? "" : phone.trim();
        if (!PHONE.matcher(tel).matches()) {
            throw new BizException(10001, "请输入有效的 11 位手机号");
        }
        if (code == null || code.isBlank()) {
            throw new BizException(10001, "请输入验证码");
        }

        smsCodeService.verify(tel, code.trim());

        AppUser u = userMapper.selectOne(Wrappers.<AppUser>lambdaQuery()
                .eq(AppUser::getPhone, tel));
        if (u == null || (u.getDeleted() != null && u.getDeleted() == 1)) {
            throw new BizException(10001, "该手机号未注册，请先注册账号");
        }

        RecoverVO vo = new RecoverVO();
        vo.setTicket(sign("R|" + u.getId() + "|" + (Instant.now().getEpochSecond() + TICKET_TTL_SECONDS)
                + "|" + randomNonce()));
        vo.setUsernameMasked(maskUsername(u.getUsername()));
        vo.setEmailMasked(maskEmail(u.getEmail()));
        vo.setPhoneMasked(maskPhone(tel));
        boolean hasPwd = u.getPasswordHash() != null && !u.getPasswordHash().isBlank();
        vo.setHasPassword(hasPwd);
        return vo;
    }

    /**
     * 用 ticket 重置密码。
     *
     * <p>不强制让已签发的旧令牌失效：当前令牌是无状态的签名令牌，没有服务端会话表。
     * 生产环境建议增加 pwd_version 参与签名，改密后旧令牌自然失效。
     */
    public void reset(String ticket, String newPassword) {
        if (ticket == null || ticket.isBlank()) {
            throw new BizException(10001, "缺少找回凭证，请重新验证手机号");
        }
        String[] parts = verify(ticket);
        // 先校验密码强度再消费凭证：弱密码失败不应让用户重新验证一次手机号
        AuthService.checkPassword(newPassword);

        String nonce = parts[3];
        long ttlSeconds = Math.max(1, Long.parseLong(parts[2]) - Instant.now().getEpochSecond());
        if (!state.setIfAbsent("recover:ticket:" + nonce, "1", Duration.ofSeconds(ttlSeconds))) {
            throw new BizException(10001, "该凭证已使用，请重新验证手机号");
        }

        long userId = Long.parseLong(parts[1]);
        AppUser u = userMapper.selectById(userId);
        if (u == null || (u.getDeleted() != null && u.getDeleted() == 1)) {
            throw new BizException(10001, "账号不存在或已注销");
        }

        userMapper.update(null, Wrappers.<AppUser>lambdaUpdate()
                .eq(AppUser::getId, userId)
                .set(AppUser::getPasswordHash, PasswordCodec.hash(newPassword)));
        log.info("[找回账号] 用户 {} 已重置密码", userId);
    }

    /* ------------------------------ 签名 ------------------------------ */

    private String sign(String payload) {
        return b64(payload.getBytes(StandardCharsets.UTF_8)) + "." + b64(hmac(payload));
    }

    /** 校验签名与有效期，返回 payload 分段；类型必须是 R（找回），防止与其他凭证混用 */
    private String[] verify(String token) {
        int dot = token.indexOf('.');
        if (dot <= 0 || dot == token.length() - 1) {
            throw new BizException(10001, "找回凭证无效");
        }
        String payload = new String(Base64.getUrlDecoder().decode(token.substring(0, dot)), StandardCharsets.UTF_8);
        String expect = b64(hmac(payload));
        String actual = token.substring(dot + 1);
        if (!MessageDigest.isEqual(expect.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8))) {
            throw new BizException(10001, "找回凭证校验失败");
        }
        String[] parts = payload.split("\\|");
        if (parts.length < 4 || !"R".equals(parts[0])) {
            throw new BizException(10001, "找回凭证类型不正确");
        }
        if (Instant.now().getEpochSecond() > Long.parseLong(parts[2])) {
            throw new BizException(10001, "找回凭证已过期，请重新验证手机号");
        }
        return parts;
    }

    private byte[] hmac(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new BizException(10001, "签名计算失败");
        }
    }

    private String b64(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String randomNonce() {
        return Long.toHexString(ThreadLocalRandom.current().nextLong() & Long.MAX_VALUE);
    }

    /* ------------------------------ 脱敏 ------------------------------ */

    /** 用户名只露前 3 位，短账号更保守 */
    private String maskUsername(String username) {
        if (username == null || username.isBlank()) {
            return "（未设置）";
        }
        if (username.length() <= 3) {
            return username.charAt(0) + "***";
        }
        return username.substring(0, 3) + "***";
    }

    /** 邮箱保留前 2 位与域名：de***@test.com */
    private String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "";
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return email.length() <= 2 ? "***" : email.substring(0, 2) + "***";
        }
        String name = email.substring(0, at);
        String domain = email.substring(at);
        String head = name.length() <= 2 ? name.substring(0, 1) : name.substring(0, 2);
        return head + "***" + domain;
    }

    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }
}
