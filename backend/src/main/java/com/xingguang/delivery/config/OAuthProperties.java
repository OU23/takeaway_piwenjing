package com.xingguang.delivery.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 第三方登录配置（SRS 9.1 多方式登录）。
 *
 * <p>每个 provider 是一套标准 OAuth2 授权码参数：授权地址、token 地址、用户信息地址、
 * clientId / clientSecret。缺任何一项都视为「未配置」，前端显示「待配置」而不是给出假入口。
 *
 * <p>{@code mock} 是内置 provider，不依赖外部网络，仅用于本地联调与自动化验证；
 * 它不读任何 URL 配置，只要求 enabled。
 */
@Component
@ConfigurationProperties(prefix = "xingguang.oauth")
@Data
public class OAuthProperties {

    /** 回调后跳回的前端基地址；为空时按请求 Host 推断 */
    private String frontendBase = "";

    private Map<String, Provider> providers = new LinkedHashMap<>();

    @Data
    public static class Provider {

        private String name;
        private boolean enabled;

        /** 平台授权页地址 */
        private String authorizeUrl;
        /** 用 code 换 access_token 的地址 */
        private String tokenUrl;
        /** 用 access_token 拉用户信息的地址 */
        private String userinfoUrl;

        private String clientId;
        private String clientSecret;
        private String scope = "openid profile";

        /** userinfo 响应里各字段的键名，不同平台命名不一致，做成可配 */
        private String openIdField = "openid";
        private String nicknameField = "nickname";
        private String avatarField = "avatar";
        /** 部分平台把用户信息包在 data 下，配置为该键则先取 data 再解析 */
        private String userinfoDataField = "";
    }

    /** provider 是否可用于发起授权：mock 只看开关，其余必须参数齐全。 */
    public boolean ready(String key, Provider p) {
        if (p == null || !p.isEnabled()) {
            return false;
        }
        if ("mock".equalsIgnoreCase(key)) {
            return true;
        }
        return notBlank(p.getAuthorizeUrl()) && notBlank(p.getTokenUrl())
                && notBlank(p.getUserinfoUrl()) && notBlank(p.getClientId())
                && notBlank(p.getClientSecret());
    }

    private boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
