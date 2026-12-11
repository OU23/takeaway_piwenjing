package com.xingguang.delivery.vo;

import lombok.Data;

/**
 * 找回账号结果（SRS 9.2 账号找回）。
 *
 * <p>账号信息一律脱敏：找回流程只用于「帮本人回忆账号」，
 * 不应把完整用户名、邮箱、手机号一次性吐给任何拿到验证码的请求。
 */
@Data
public class RecoverVO {

    /** 一次性凭证：用于后续重置密码，5 分钟有效、用后作废 */
    private String ticket;

    /** 脱敏用户名：dem*** */
    private String usernameMasked;

    /** 脱敏邮箱：de***@test.com；未绑定为空 */
    private String emailMasked;

    /** 脱敏手机号：138****1111 */
    private String phoneMasked;

    /** 是否设置过密码（第三方登录用户可能没有密码） */
    private Boolean hasPassword;
}
