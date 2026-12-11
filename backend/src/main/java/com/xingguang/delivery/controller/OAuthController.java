package com.xingguang.delivery.controller;

import com.xingguang.delivery.common.Result;
import com.xingguang.delivery.service.OAuthService;
import com.xingguang.delivery.vo.AuthVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * 第三方登录（SRS 9.1）：OAuth2 授权码模式。
 *
 * <p>authorize 与 callback 都用 302 跳转而不是返回 JSON——它们是浏览器导航，
 * 返回 JSON 用户会看到一屏原始文本。callback 最终 302 回前端并带一次性 ticket。
 */
@Tag(name = "16 第三方登录")
@RestController
@RequestMapping("/api/v1/auth/oauth")
public class OAuthController {

    private final OAuthService oauthService;

    public OAuthController(OAuthService oauthService) {
        this.oauthService = oauthService;
    }

    @Operation(summary = "可用第三方登录渠道", description = "未配置的渠道 ready=false，前端显示「待配置」")
    @GetMapping("/providers")
    public Result<List<Map<String, Object>>> providers() {
        return Result.ok(oauthService.listProviders());
    }

    @Operation(summary = "发起授权", description = "302 跳转到平台授权页；mock 渠道直接回调本服务")
    @GetMapping("/{provider}/authorize")
    public void authorize(@PathVariable String provider, HttpServletRequest request,
                          HttpServletResponse response) throws IOException {
        response.sendRedirect(oauthService.authorizeOrError(provider, request));
    }

    @Operation(summary = "授权回调", description = "平台回调：换 token、拉用户信息、绑定或建号，302 回前端带 ticket")
    @GetMapping("/{provider}/callback")
    public void callback(@PathVariable String provider,
                         @RequestParam(required = false) String code,
                         @RequestParam(required = false) String state,
                         HttpServletRequest request,
                         HttpServletResponse response) throws IOException {
        response.sendRedirect(oauthService.callbackRedirect(provider, code, state, request));
    }

    @Operation(summary = "用 ticket 换令牌", description = "ticket 一次性、120 秒有效；成功返回与普通登录一致的 AuthVO")
    @PostMapping("/exchange")
    public Result<AuthVO> exchange(@RequestBody Map<String, Object> body) {
        Object ticket = body.get("ticket");
        return Result.ok(oauthService.exchange(ticket == null ? null : String.valueOf(ticket)));
    }
}
