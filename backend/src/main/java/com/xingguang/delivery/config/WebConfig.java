package com.xingguang.delivery.config;

import com.xingguang.delivery.config.AdminAuthInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;

/**
 * 跨域配置（H3 修复）：白名单化，不再允许任意来源携带凭据跨域。
 *
 * <p>默认放行本机前端 dev server（5173 用户端 / 8081 运营后台 / 8086 商家端）
 * 以及网关 9000、Capacitor WebView 场景；生产环境通过
 * {@code XG_CORS_ORIGINS}（逗号分隔）注入正式域名，默认白名单自动失效。
 *
 * <p><b>WebView 说明</b>：Capacitor 配置 {@code androidScheme: "https"} 后，App 内页面
 * Origin 为 {@code https://localhost}（iOS 常见 {@code capacitor://localhost}），
 * 发请求到 {@code http://10.0.2.2:8090}（Android 模拟器宿主回环）。这类 Origin 与
 * 浏览器 dev server 完全不同，历史上因未入白名单导致预检 403 被误判为"登录失败"。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private static final String[] DEFAULT_ORIGINS = {
            // 本地 dev server
            "http://localhost:5173", "http://127.0.0.1:5173",
            "http://localhost:8081", "http://127.0.0.1:8081",
            "http://localhost:8082", "http://127.0.0.1:8082",
            "http://localhost:8086", "http://127.0.0.1:8086",
            // 本地 Node 网关
            "http://localhost:9000", "http://127.0.0.1:9000",
            // Capacitor / Android WebView（App 内页面 Origin）
            "https://localhost", "http://localhost", "capacitor://localhost",
            // Android 模拟器直连宿主后端
            "http://10.0.2.2:8090",
            // 真机 H5 联调：手机从局域网 IP 打开前端，Origin 会是下面的内网地址。
            // 这里用通配符匹配私有网段；生产环境必须用 XG_CORS_ORIGINS 显式覆盖。
            "http://10.*:*", "http://192.168.*:*",
            "http://172.16.*:*", "http://172.17.*:*", "http://172.18.*:*", "http://172.19.*:*",
            "http://172.20.*:*", "http://172.21.*:*", "http://172.22.*:*", "http://172.23.*:*",
            "http://172.24.*:*", "http://172.25.*:*", "http://172.26.*:*", "http://172.27.*:*",
            "http://172.28.*:*", "http://172.29.*:*", "http://172.30.*:*", "http://172.31.*:*"
    };

    @Value("${xingguang.cors.allowed-origins:}")
    private String configuredOrigins;

    private final AdminAuthInterceptor adminAuthInterceptor;

    public WebConfig(AdminAuthInterceptor adminAuthInterceptor) {
        this.adminAuthInterceptor = adminAuthInterceptor;
    }

    /**
     * 后台入口统一鉴权（P0-1 / M3 根治）：所有 {@code /api/v1/admin/**} 先过拦截器，
     * 仅登录接口放行。读接口不再依赖业务代码记得手写 currentAdmin.user()。
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(adminAuthInterceptor)
                .addPathPatterns("/api/v1/admin/**")
                .excludePathPatterns("/api/v1/admin/login");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns(origins())
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .exposedHeaders("Idempotency-Key")
                .allowCredentials(true)
                .maxAge(3600);
    }

    private String[] origins() {
        if (configuredOrigins != null && !configuredOrigins.isBlank()) {
            return Arrays.stream(configuredOrigins.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toArray(String[]::new);
        }
        return DEFAULT_ORIGINS;
    }
}
