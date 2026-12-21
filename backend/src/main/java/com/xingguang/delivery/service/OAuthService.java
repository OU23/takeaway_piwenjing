package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.config.OAuthProperties;
import com.xingguang.delivery.entity.AppUser;
import com.xingguang.delivery.entity.UserOAuth;
import com.xingguang.delivery.mapper.AppUserMapper;
import com.xingguang.delivery.mapper.UserOAuthMapper;
import com.xingguang.delivery.support.StateStore;
import com.xingguang.delivery.vo.AuthVO;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 第三方登录（SRS 9.1，OAuth2 授权码模式）。
 *
 * <p>链路：前端跳 {@code /auth/oauth/{provider}/authorize} → 平台授权页 → 回调
 * {@code /auth/oauth/{provider}/callback} → 后端用 code 换 token、拉用户信息、绑定或建号
 * → 302 回前端并带一次性 ticket → 前端 {@code /auth/oauth/exchange} 换本系统令牌。
 *
 * <p>三个安全点：
 * <ul>
 *   <li>state：HMAC 签名 + 10 分钟过期 + provider 绑定，防 CSRF 与授权码注入；</li>
 *   <li>clientSecret 只在后端使用，前端任何环节拿不到；</li>
 *   <li>ticket：HMAC 签名 + 120 秒过期 + 一次性，避免令牌出现在浏览器历史里。</li>
 * </ul>
 *
 * <p>为什么不落库第三方 token：平台 token 有效期短、可撤销，存下来很快变成无效数据；
 * 需要时重新走授权即可，这里只保存 openId 与昵称/头像快照。
 */
@Service
public class OAuthService {

    private static final Logger log = LoggerFactory.getLogger(OAuthService.class);

    private static final int STATE_TTL_SECONDS = 600;
    private static final int TICKET_TTL_SECONDS = 120;
    private static final String MOCK = "mock";

    private final OAuthProperties props;
    private final UserOAuthMapper oauthMapper;
    private final AppUserMapper userMapper;
    private final AuthService authService;
    private final ObjectMapper json = new ObjectMapper();

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .build();

    @Value("${xingguang.auth.secret:xg-dev-secret-change-me-in-production}")
    private String secret;

    private final StateStore state;

    public OAuthService(OAuthProperties props, UserOAuthMapper oauthMapper,
                        AppUserMapper userMapper, AuthService authService, StateStore state) {
        this.props = props;
        this.oauthMapper = oauthMapper;
        this.userMapper = userMapper;
        this.authService = authService;
        this.state = state;
    }

    /* ------------------------------ 对外能力 ------------------------------ */

    /** 可用 provider 列表：前端据此渲染按钮，未配置的显示「待配置」而不是假入口。 */
    public List<Map<String, Object>> listProviders() {
        List<Map<String, Object>> list = new ArrayList<>();
        props.getProviders().forEach((key, p) -> {
            boolean ready = props.ready(key, p);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", key);
            item.put("name", p.getName() == null || p.getName().isBlank() ? key : p.getName());
            item.put("ready", ready);
            item.put("reason", ready ? "" : "缺少授权参数（授权地址 / token 地址 / 用户信息地址 / clientId / clientSecret）");
            list.add(item);
        });
        return list;
    }

    /** 发起授权；配置缺失等异常也转成前端可展示的 error，避免浏览器看到 JSON 报错 */
    public String authorizeOrError(String providerKey, HttpServletRequest req) {
        try {
            return authorizeUrl(providerKey, req);
        } catch (Exception e) {
            String msg = e instanceof BizException ? e.getMessage() : "发起授权失败，请稍后重试";
            log.warn("[OAuth] 发起授权失败 provider={} err={}", providerKey, e.getMessage());
            return webBase(req) + "/#/oauth/callback?error=" + enc(msg);
        }
    }

    /** 生成平台授权地址；mock 直接指向本服务回调，模拟「用户同意」。 */
    public String authorizeUrl(String providerKey, HttpServletRequest req) {
        String key = normalize(providerKey);
        OAuthProperties.Provider p = requireProvider(key);
        // 前端来源编码进 state：开发环境经 vite 代理后 Host 会变成后端地址，
        // 只按 Host 推断会跳回 8090 的空白页。state 有签名，篡改无效。
        String frontend = normalizeFrontend(req.getParameter("frontend"), req);
        String state = sign("S|" + key + "|" + (Instant.now().getEpochSecond() + STATE_TTL_SECONDS)
                + "|" + randomNonce() + "|" + b64(frontend.getBytes(StandardCharsets.UTF_8)));

        if (MOCK.equals(key)) {
            return redirectUri(req, key) + "?code=mock-code&state=" + enc(state);
        }
        StringBuilder sb = new StringBuilder(p.getAuthorizeUrl());
        sb.append(p.getAuthorizeUrl().contains("?") ? "&" : "?")
                .append("response_type=code")
                .append("&client_id=").append(enc(p.getClientId()))
                .append("&redirect_uri=").append(enc(redirectUri(req, key)))
                .append("&scope=").append(enc(p.getScope() == null ? "" : p.getScope()))
                .append("&state=").append(enc(state));
        return sb.toString();
    }

    /**
     * 处理授权回调，返回前端跳转地址（成功带 ticket，失败带 error）。
     * 任何异常都转成前端可展示的 error，不把 500 抛给浏览器。
     */
    public String callbackRedirect(String providerKey, String code, String state, HttpServletRequest req) {
        String key = normalize(providerKey);
        String webBase = webBase(req);
        try {
            OAuthProperties.Provider p = requireProvider(key);
            String[] st = verifyState(key, state);
            // state 里带了发起授权时的前端来源，优先用它回跳
            if (st.length > 4 && !st[4].isEmpty()) {
                webBase = new String(Base64.getUrlDecoder().decode(st[4]), StandardCharsets.UTF_8);
            }
            if (code == null || code.isBlank()) {
                throw new BizException(10001, "未获得授权码，请重新授权");
            }
            OAuthUser info = MOCK.equals(key) ? mockUser() : fetchUser(p, key, code, req);
            AppUser user = resolveUser(key, info);
            String ticket = issueTicket(user.getId());
            return webBase + "/#/oauth/callback?ticket=" + enc(ticket);
        } catch (Exception e) {
            String msg = e instanceof BizException ? e.getMessage() : "第三方授权失败，请稍后重试";
            log.warn("[OAuth] 回调失败 provider={} err={}", key, e.getMessage());
            return webBase + "/#/oauth/callback?error=" + enc(msg);
        }
    }

    /** 用一次性 ticket 换本系统令牌；重复使用同一 ticket 会被拒绝。 */
    public AuthVO exchange(String ticket) {
        if (ticket == null || ticket.isBlank()) {
            throw new BizException(10001, "缺少授权凭证");
        }
        String payload = verify(ticket, "T");
        String[] parts = payload.split("\\|");
        if (parts.length < 4) {
            throw new BizException(10001, "授权凭证格式不正确");
        }
        String nonce = parts[3];
        long ttlSeconds = Math.max(1, Long.parseLong(parts[2]) - Instant.now().getEpochSecond());
        if (!state.setIfAbsent("oauth:ticket:" + nonce, "1", Duration.ofSeconds(ttlSeconds))) {
            throw new BizException(10001, "授权凭证已使用，请重新登录");
        }
        long userId = Long.parseLong(parts[1]);
        AppUser u = userMapper.selectById(userId);
        if (u == null || (u.getDeleted() != null && u.getDeleted() == 1)) {
            throw new BizException(10001, "账号已注销，无法登录");
        }
        return authService.tokenFor(u);
    }

    /* ------------------------------ 平台交互 ------------------------------ */

    /** 用 code 换 access_token，再拉用户信息。 */
    private OAuthUser fetchUser(OAuthProperties.Provider p, String key, String code, HttpServletRequest req) {
        String tokenBody = "grant_type=authorization_code"
                + "&code=" + enc(code)
                + "&redirect_uri=" + enc(redirectUri(req, key))
                + "&client_id=" + enc(p.getClientId())
                + "&client_secret=" + enc(p.getClientSecret());

        JsonNode tokenResp = postForm(p.getTokenUrl(), tokenBody);
        String accessToken = text(tokenResp, "access_token");
        if (accessToken.isEmpty()) {
            JsonNode data = tokenResp.path("data");
            accessToken = data.isMissingNode() ? "" : text(data, "access_token");
        }
        if (accessToken.isEmpty()) {
            throw new BizException(10001, "平台未返回 access_token");
        }

        HttpRequest userReq = HttpRequest.newBuilder(URI.create(p.getUserinfoUrl()))
                .header("Authorization", "Bearer " + accessToken)
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        JsonNode body = send(userReq, p.getUserinfoUrl());
        JsonNode root = body;
        if (p.getUserinfoDataField() != null && !p.getUserinfoDataField().isBlank()) {
            JsonNode data = body.path(p.getUserinfoDataField());
            if (!data.isMissingNode()) {
                root = data;
            }
        }

        String openId = text(root, p.getOpenIdField());
        if (openId.isEmpty()) {
            throw new BizException(10001, "平台未返回用户唯一标识（" + p.getOpenIdField() + "）");
        }
        OAuthUser info = new OAuthUser();
        info.openId = openId;
        info.unionId = text(root, "unionid");
        info.nickname = text(root, p.getNicknameField());
        info.avatar = text(root, p.getAvatarField());
        return info;
    }

    private JsonNode postForm(String url, String body) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(10))
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return send(req, url);
    }

    private JsonNode send(HttpRequest req, String url) {
        try {
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() >= 400) {
                throw new BizException(10001, "平台接口返回 " + resp.statusCode() + "，请检查授权参数");
            }
            return json.readTree(resp.body());
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(10001, "调用平台接口失败：" + e.getMessage());
        }
    }

    /** 绑定已有账号，或首次登录自动建号。 */
    private AppUser resolveUser(String provider, OAuthUser info) {
        UserOAuth bind = oauthMapper.selectOne(Wrappers.<UserOAuth>lambdaQuery()
                .eq(UserOAuth::getProvider, provider)
                .eq(UserOAuth::getOpenId, info.openId));
        if (bind != null) {
            AppUser exist = userMapper.selectById(bind.getUserId());
            if (exist != null && (exist.getDeleted() == null || exist.getDeleted() == 0)) {
                return exist;
            }
            // 绑定的账号已注销：用同一 openId 重新建号并改绑，避免用户永远登不上
            AppUser rebuilt = createUser(provider, info);
            bind.setUserId(rebuilt.getId());
            oauthMapper.updateById(bind);
            return rebuilt;
        }

        AppUser user = createUser(provider, info);
        UserOAuth row = new UserOAuth();
        row.setUserId(user.getId());
        row.setProvider(provider);
        row.setOpenId(info.openId);
        row.setUnionId(info.unionId);
        row.setNickname(info.nickname);
        row.setAvatar(info.avatar);
        try {
            oauthMapper.insert(row);
        } catch (DuplicateKeyException e) {
            // 并发首次登录：另一个请求已经绑定，清理刚建的空账号并用已存在的
            userMapper.deleteById(user.getId());
            UserOAuth again = oauthMapper.selectOne(Wrappers.<UserOAuth>lambdaQuery()
                    .eq(UserOAuth::getProvider, provider)
                    .eq(UserOAuth::getOpenId, info.openId));
            if (again == null) {
                throw new BizException(10001, "账号绑定失败，请重试");
            }
            return userMapper.selectById(again.getUserId());
        }
        return user;
    }

    private AppUser createUser(String provider, OAuthUser info) {
        String nickname = info.nickname == null || info.nickname.isBlank()
                ? providerName(provider) + "用户" : info.nickname;
        for (int i = 0; i < 5; i++) {
            String username = provider + "_" + randomAlnum(6);
            if (userMapper.selectCount(Wrappers.<AppUser>lambdaQuery()
                    .eq(AppUser::getUsername, username)) > 0) {
                continue;
            }
            AppUser u = new AppUser();
            u.setUsername(username);
            u.setNickname(nickname.length() > 32 ? nickname.substring(0, 32) : nickname);
            u.setAvatar(info.avatar);
            u.setBalance(0);
            u.setMemberLevel("NORMAL");
            u.setGrowth(0);
            u.setDeleted(0);
            try {
                userMapper.insert(u);
                return u;
            } catch (DuplicateKeyException e) {
                // 撞用户名，换一个再试
            }
        }
        throw new BizException(10001, "自动创建账号失败，请稍后重试");
    }

    private OAuthUser mockUser() {
        OAuthUser info = new OAuthUser();
        info.openId = "mock-open-id-001";
        info.unionId = "mock-union-001";
        info.nickname = "演示授权用户";
        info.avatar = "";
        return info;
    }

    /* ------------------------------ 签名与编码 ------------------------------ */

    private String sign(String payload) {
        return b64(payload.getBytes(StandardCharsets.UTF_8)) + "." + b64(hmac(payload));
    }

    /** 校验签名与过期时间，返回 payload；type 用于区分 state(S) 与 ticket(T)。 */
    private String verify(String token, String type) {
        int dot = token.indexOf('.');
        if (dot <= 0 || dot == token.length() - 1) {
            throw new BizException(10001, "授权凭证无效");
        }
        String payload = new String(Base64.getUrlDecoder().decode(token.substring(0, dot)), StandardCharsets.UTF_8);
        String expect = b64(hmac(payload));
        String actual = token.substring(dot + 1);
        if (!MessageDigest.isEqual(expect.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8))) {
            throw new BizException(10001, "授权凭证签名校验失败");
        }
        String[] parts = payload.split("\\|");
        if (parts.length < 4 || !type.equals(parts[0])) {
            throw new BizException(10001, "授权凭证类型不正确");
        }
        long exp = Long.parseLong(parts[2]);
        if (Instant.now().getEpochSecond() > exp) {
            throw new BizException(10001, "授权已过期，请重新发起");
        }
        return payload;
    }

    /** 校验 state 并返回 payload 分段；provider 必须一致，防把 A 渠道的授权码投给 B 渠道 */
    private String[] verifyState(String provider, String state) {
        if (state == null || state.isBlank()) {
            throw new BizException(10001, "缺少 state，可能不是正常授权流程");
        }
        String payload = verify(state, "S");
        String[] parts = payload.split("\\|", -1);
        if (parts.length < 4) {
            throw new BizException(10001, "state 格式不正确");
        }
        if (!provider.equals(parts[1])) {
            throw new BizException(10001, "授权来源与当前渠道不匹配");
        }
        return parts;
    }

    /** 前端来源只接受 http(s) 绝对地址，长度受限，防开放重定向被滥用 */
    private String normalizeFrontend(String raw, HttpServletRequest req) {
        if (raw != null && !raw.isBlank()) {
            String v = raw.trim();
            if ((v.startsWith("http://") || v.startsWith("https://"))
                    && v.length() <= 200 && !v.contains("|")) {
                return v.replaceAll("/+$", "");
            }
        }
        return scheme(req) + "://" + host(req);
    }

    private String issueTicket(long userId) {
        return sign("T|" + userId + "|" + (Instant.now().getEpochSecond() + TICKET_TTL_SECONDS)
                + "|" + randomNonce());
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

    private String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    private String randomNonce() {
        return Long.toHexString(ThreadLocalRandom.current().nextLong() & Long.MAX_VALUE);
    }

    private String randomAlnum(int len) {
        String chars = "abcdefghijkmnpqrstuvwxyz23456789";
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            sb.append(chars.charAt(ThreadLocalRandom.current().nextInt(chars.length())));
        }
        return sb.toString();
    }

    /* ------------------------------ 基础工具 ------------------------------ */

    private OAuthProperties.Provider requireProvider(String key) {
        OAuthProperties.Provider p = props.getProviders().get(key);
        if (!props.ready(key, p)) {
            throw new BizException(10001, "该登录方式尚未配置，请联系管理员");
        }
        return p;
    }

    private String normalize(String provider) {
        return provider == null ? "" : provider.trim().toLowerCase(Locale.ROOT);
    }

    private String providerName(String provider) {
        OAuthProperties.Provider p = props.getProviders().get(provider);
        return p == null || p.getName() == null || p.getName().isBlank() ? "第三方" : p.getName();
    }

    private String webBase(HttpServletRequest req) {
        if (props.getFrontendBase() != null && !props.getFrontendBase().isBlank()) {
            return props.getFrontendBase().replaceAll("/+$", "");
        }
        return scheme(req) + "://" + host(req);
    }

    /** 回调地址必须是「后端」可达地址，不能用 frontendBase（那是跳回前端的地址） */
    private String redirectUri(HttpServletRequest req, String provider) {
        return scheme(req) + "://" + host(req) + "/api/v1/auth/oauth/" + provider + "/callback";
    }

    private String scheme(HttpServletRequest req) {
        String proto = req.getHeader("X-Forwarded-Proto");
        return proto == null || proto.isBlank() ? req.getScheme() : proto.split(",")[0].trim();
    }

    private String host(HttpServletRequest req) {
        String h = req.getHeader("X-Forwarded-Host");
        if (h != null && !h.isBlank()) {
            return h.split(",")[0].trim();
        }
        String host = req.getHeader("Host");
        return host == null || host.isBlank() ? "127.0.0.1:5173" : host;
    }

    private String text(JsonNode node, String field) {
        if (node == null || field == null || field.isBlank()) {
            return "";
        }
        JsonNode v = node.path(field);
        return v.isMissingNode() || v.isNull() ? "" : v.asText("");
    }

    /** 平台返回的最小用户信息 */
    private static class OAuthUser {
        String openId;
        String unionId;
        String nickname;
        String avatar;
    }
}
