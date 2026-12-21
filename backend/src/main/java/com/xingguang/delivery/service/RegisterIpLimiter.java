package com.xingguang.delivery.service;

import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.support.StateStore;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

/**
 * 同 IP 注册限频（SRS 4.6 风控最小版）。
 *
 * <p>滑动窗口通过 {@link StateStore} 实现：开启 Redis 后多实例共享窗口，
 * 关闭时回退内存；本地默认绕过 127.0.0.1，生产必须设
 * {@code XG_REGISTER_IP_LOCAL_BYPASS=false}。
 */
@Component
public class RegisterIpLimiter {

    private static final Logger log = LoggerFactory.getLogger(RegisterIpLimiter.class);

    private final StateStore state;

    @Value("${xingguang.security.register-ip-limit:5}")
    private int limit;

    @Value("${xingguang.security.register-ip-window-minutes:60}")
    private int windowMinutes;

    @Value("${xingguang.security.register-ip-local-bypass:true}")
    private boolean localBypass;

    public RegisterIpLimiter(StateStore state) {
        this.state = state;
    }

    /** 校验通过才放行；超限抛 10001，不消耗额外额度 */
    public void check(String rawIp) {
        String ip = normalize(rawIp);
        if (ip.isEmpty() || (localBypass && isLocal(ip))) {
            return;
        }

        long now = System.currentTimeMillis();
        long cutoff = now - (long) windowMinutes * 60_000L;
        String key = "risk:register-ip:" + ip;
        String member = now + "-" + UUID.randomUUID();
        boolean allowed = state.tryWindow(key, member, now, cutoff, limit, Duration.ofMinutes(windowMinutes));
        if (!allowed) {
            log.warn("[风控] 同 IP 注册超限 ip={} count={} limit={} window={}min store={}",
                    maskIp(ip), state.zCard(key), limit, windowMinutes,
                    state.distributed() ? "redis" : "memory");
            throw new BizException(10001, "注册过于频繁，请 " + windowMinutes + " 分钟后再试");
        }
    }

    /** 取真实 IP：优先 X-Forwarded-For 第一段，再 X-Real-IP，最后远端地址 */
    public static String from(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            String first = xff.split(",")[0].trim();
            if (!first.isEmpty()) return first;
        }
        String xReal = req.getHeader("X-Real-IP");
        if (xReal != null && !xReal.isBlank()) return xReal.trim();
        return req.getRemoteAddr();
    }

    private String normalize(String ip) {
        if (ip == null || ip.isBlank()) return "";
        String v = ip.trim();
        return v.length() > 64 ? v.substring(0, 64) : v;
    }

    private boolean isLocal(String ip) {
        return "127.0.0.1".equals(ip) || "::1".equals(ip)
                || "0:0:0:0:0:0:0:1".equals(ip) || "localhost".equalsIgnoreCase(ip);
    }

    private String maskIp(String ip) {
        int dot = ip.lastIndexOf('.');
        if (dot > 0) return ip.substring(0, dot + 1) + "***";
        return ip.substring(0, Math.min(4, ip.length())) + "***";
    }
}
