package com.xingguang.delivery.controller;

import com.xingguang.delivery.common.Result;
import com.xingguang.delivery.service.RecoverService;
import com.xingguang.delivery.vo.RecoverVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 找回账号（SRS 9.2）：手机号 + 短信验证码 → 脱敏账号 → 一次性凭证 → 重置密码。
 *
 * <p>两步分开是必要的：第一步只做身份核验并返回脱敏信息，
 * 第二步才允许改密码，避免「验证码一给出去就能直接改密码」。
 */
@Tag(name = "17 找回账号")
@RestController
@RequestMapping("/api/v1/auth/recover")
public class RecoverController {

    private final RecoverService recoverService;

    public RecoverController(RecoverService recoverService) {
        this.recoverService = recoverService;
    }

    @Operation(summary = "验证手机号并找回账号",
            description = "校验短信验证码（通过即作废），返回脱敏用户名/邮箱/手机号与 5 分钟一次性凭证")
    @PostMapping("/lookup")
    public Result<RecoverVO> lookup(@RequestBody Map<String, Object> body) {
        Object phone = body.get("phone");
        Object code = body.get("code");
        return Result.ok(recoverService.lookup(
                phone == null ? null : String.valueOf(phone),
                code == null ? null : String.valueOf(code)));
    }

    @Operation(summary = "重置密码",
            description = "凭证一次性、5 分钟有效；新密码需 8-64 位且同时含字母与数字")
    @PostMapping("/reset")
    public Result<Void> reset(@RequestBody Map<String, Object> body) {
        Object ticket = body.get("ticket");
        Object password = body.get("newPassword");
        recoverService.reset(
                ticket == null ? null : String.valueOf(ticket),
                password == null ? null : String.valueOf(password));
        return Result.ok(null);
    }
}
