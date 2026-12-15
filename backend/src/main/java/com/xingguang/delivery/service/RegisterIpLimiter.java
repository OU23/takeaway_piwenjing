package com.xingguang.delivery.service;

import com.xingguang.delivery.common.BizException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 同 IP 注册限频（SRS 4.6 风控最小版）。
 *
 * <p>滑动窗口：记录每个 IP 最近 N 分钟内的注册时间戳，超限直接拒绝注册。
 * 只防「同 IP 连续注册」这种最低成本的小号方式；代理池/多 IP 需要设备指纹等更强手段。
 *
 * <p>本地默认绕过 127.0.0.1，否则开发环境跑几次注册就会被自己拦住；
 * 生产必须把 {@code XG_REGISTER_IP_LOCAL_BYPASS=false}。
 *
 * <p>用内存实现是因为这是单机演示系统的最小版本；多实例部署时应换成 Redis，
 * 否则每个实例各记各的窗口，限频形同虚设。
 */
@Component
public class RegisterIpLimiter {

    private static final Logger log = LoggerFactory.getLogger(RegisterIpLimiter.class);

    private final ConcurrentHashMap<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    @Value("${xingguang.security.register-ip-limit:5}")
    private int limit;

    @Value("${xingguang.security.register-ip-window-minutes:60}")
    private int windowMinutes;

    @Value("${xingguang.security.register-ip-local-bypass:true}")
    private boolean localBypass;

    /** 校验通过才放行；超限抛 10001，不消耗额外额度 */
    public void check(String rawIp) {
        String ip = normalize(rawIp);
        if (ip.isEmpty()) {
            return; // 取不到 IP 时不拦，避免误伤特殊网络环境
        }
        if (localBypass && isLocal(ip)) {
            return;
        }

        long now = System.currentTimeMillis();
        long cutoff = now - (long) windowMinutes * 60_000L;
        Deque<Long> times = hits.computeIfAbsent(ip, k -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && times.peekFirst() < cutoff) {
                times.pollFirst();
            }
            if (times.size() >= limit) {
                log.warn("[风控] 同 IP 注册超限 ip={} count={} limit={} window={}min",
                        maskIp(ip), times.size(), limit, windowMinutes);
                throw new BizException(10001, "注册过于频繁，请 " + windowMinutes + " 分钟后再试");
            }
            times.addLast(now);
        }

        // 顺手清理过期 IP，防止长期运行内存缓慢增长
        if (hits.size() > 5000) {
            hits.keySet().removeIf(key -> {
                Deque<Long> dq = hits.get(key);
                if (dq == null) {
                    return true;
                }
                synchronized (dq) {
                    while (!dq.isEmpty() && dq.peekFirst() < cutoff) {
                        dq.pollFirst();
                    }
                    return dq.isEmpty();
                }
            });
        }
    }

    /** 取真实 IP：优先 X-Forwarded-For 第一段（经网关/nginx 时），再 X-Real-IP，最后远端地址 */
    public static String from(HttpServletRequest req) {
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            String first = xff.split(",")[0].trim();
            if (!first.isEmpty()) {
                return first;
            }
        }
        String xReal = req.getHeader("X-Real-IP");
        if (xReal != null && !xReal.isBlank()) {
            return xReal.trim();
        }
        return req.getRemoteAddr();
    }

    private String normalize(String ip) {
        if (ip == null || ip.isBlank()) {
            return "";
        }
        String v = ip.trim();
        return v.length() > 64 ? v.substring(0, 64) : v;
    }

    private boolean isLocal(String ip) {
        return "127.0.0.1".equals(ip) || "::1".equals(ip)
                || "0:0:0:0:0:0:0:1".equals(ip) || "localhost".equalsIgnoreCase(ip);
    }

    /** 日志里 IP 打码，不写全量 */
    private String maskIp(String ip) {
        int dot = ip.lastIndexOf('.');
        if (dot > 0) {
            return ip.substring(0, dot + 1) + "***";
        }
        return ip.substring(0, Math.min(4, ip.length())) + "***";
    }
}
