package com.xingguang.delivery.config;

import com.xingguang.delivery.support.CurrentAdmin;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 运营后台统一鉴权拦截器（P0-1 / 历史 M3 根治）。
 *
 * <p>此前鉴权靠各 Controller / Service「谁调用谁手写」，读接口漏写即整组裸奔。
 * 本拦截器在入口处对 {@code /api/v1/admin/**} 统一校验身份（放行 login），
 * 任何后台接口——包括只读接口与今后新增的接口——未认证一律由
 * {@link CurrentAdmin#user()} 抛出 401，不再依赖业务代码记得调用。
 *
 * <p>演示环境（demo-identity-enabled=true）下 {@code user()} 会回落演示超管，
 * 保持本地 / e2e 可用；生产环境该开关必须为 false（见 StartupGuard fail-fast）。
 * 写接口的 RBAC（requireManage）仍由 Service 保留，二者互不替代。
 */
@Component
public class AdminAuthInterceptor implements HandlerInterceptor {

    private final CurrentAdmin currentAdmin;

    public AdminAuthInterceptor(CurrentAdmin currentAdmin) {
        this.currentAdmin = currentAdmin;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // 触发统一身份校验：未认证抛 BizException(11001)，由 GlobalExceptionHandler 收敛为统一返回体
        currentAdmin.user();
        return true;
    }
}
