package com.xingguang.delivery.config;

import com.xingguang.delivery.common.TraceId;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * B-17：链路 ID 生命周期管理。
 *
 * <p>此前 TraceId 用 ThreadLocal 且全项目从不调用 clear()，线程池复用线程时
 * 同一 traceId 会出现在多个无关请求里。本过滤器在请求入口初始化、finally 清理，
 * 保证一个请求一个 ID。Controller 构造 Result 时读取发生在 finally 之前，不受影响。
 */
@Component
public class TraceIdFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            // 入口即生成，确保日志与响应体使用同一个 ID
            TraceId.current();
            filterChain.doFilter(request, response);
        } finally {
            TraceId.clear();
        }
    }
}
