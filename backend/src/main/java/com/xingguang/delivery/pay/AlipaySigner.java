package com.xingguang.delivery.pay;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;

/**
 * 支付宝 RSA2（SHA256withRSA）签名与验签，零第三方依赖的手写实现。
 *
 * <p>签名规则（开放平台文档）：除 {@code sign} 与 {@code sign_type} 外的所有非空参数，
 * 按 key 的 ASCII 升序拼成 {@code k1=v1&k2=v2...}（值<b>不做</b> URL 编码、原样保留双引号），
 * 用应用私钥 SHA256withRSA 签名后 Base64。
 *
 * <p>异步回调验签：同样规则拼串，但用<b>支付宝公钥</b>验证，任何字段被篡改都会验签失败。
 * 不引入 alipay-sdk，是为了保持后端零新增依赖；规则覆盖 page.pay 发起与异步通知验签两条主链路。
 */
public final class AlipaySigner {

    private AlipaySigner() {
    }

    /** 待签名串：按 key ASCII 排序，过滤空值与 sign/sign_type */
    public static String buildSignContent(Map<String, String> params) {
        TreeMap<String, String> sorted = new TreeMap<>(params);
        sorted.remove("sign");
        sorted.remove("sign_type");
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            String v = e.getValue();
            if (v == null || v.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(e.getKey()).append('=').append(v);
        }
        return sb.toString();
    }

    /** 应用私钥（PKCS8 Base64 单行）签名，返回 Base64 */
    public static String sign(Map<String, String> params, String appPrivateKeyBase64) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(stripPem(appPrivateKeyBase64));
            PrivateKey key = KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(keyBytes));
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(key);
            signature.update(buildSignContent(params).getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature.sign());
        } catch (Exception e) {
            throw new IllegalStateException("支付宝签名失败（检查应用私钥是否为 PKCS8 格式）", e);
        }
    }

    /** 用支付宝公钥验签：true 表示参数未被篡改且确实来自支付宝 */
    public static boolean verify(Map<String, String> params, String alipayPublicKeyBase64) {
        try {
            byte[] keyBytes = Base64.getDecoder().decode(stripPem(alipayPublicKeyBase64));
            PublicKey key = KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(keyBytes));
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initVerify(key);
            signature.update(buildSignContent(params).getBytes(StandardCharsets.UTF_8));
            String sign = params.get("sign");
            if (sign == null || sign.isBlank()) {
                return false;
            }
            return signature.verify(Base64.getDecoder().decode(sign));
        } catch (Exception e) {
            // 密钥格式错误 / sign 非 Base64 都按验签失败处理，不向调用方泄露细节
            return false;
        }
    }

    /** 兼容带 BEGIN/END 头或多行粘贴的密钥文本 */
    private static String stripPem(String raw) {
        return raw == null ? "" : raw.replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s+", "");
    }
}
