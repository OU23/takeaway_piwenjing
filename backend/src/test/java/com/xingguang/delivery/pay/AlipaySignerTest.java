package com.xingguang.delivery.pay;

import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 支付宝 RSA2 签名/验签逻辑自测：不依赖真实沙箱凭据，
 * 用本地生成的密钥对验证「自签自验通过 + 篡改拒验 + 空值与 sign_type 不参与签名」三条规则。
 */
class AlipaySignerTest {

    private final KeyPair pair = generate();

    private static KeyPair generate() {
        try {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
            gen.initialize(2048);
            return gen.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String privateKey() {
        return Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
    }

    private String publicKey() {
        return Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
    }

    @Test
    void signAndVerifyRoundTrip() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("app_id", "9021000123456789");
        params.put("biz_content", "{\"out_trade_no\":\"PAY123\",\"total_amount\":\"12.34\"}");
        params.put("charset", "utf-8");
        params.put("method", "alipay.trade.page.pay");
        params.put("sign_type", "RSA2");
        params.put("timestamp", "2026-11-18 10:00:00");
        params.put("version", "1.0");

        String sign = AlipaySigner.sign(params, privateKey());
        Map<String, String> toVerify = new LinkedHashMap<>(params);
        toVerify.put("sign", sign);
        assertTrue(AlipaySigner.verify(toVerify, publicKey()), "自签自验必须通过");
    }

    @Test
    void tamperedFieldFailsVerify() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("app_id", "9021000123456789");
        params.put("out_trade_no", "PAY123");
        params.put("total_amount", "12.34");
        params.put("sign_type", "RSA2");

        String sign = AlipaySigner.sign(params, privateKey());

        Map<String, String> tampered = new LinkedHashMap<>(params);
        tampered.put("sign", sign);
        // 攻击场景：把金额从 12.34 改成 0.01 再带原签名回调
        tampered.put("total_amount", "0.01");
        assertFalse(AlipaySigner.verify(tampered, publicKey()), "金额被篡改必须验签失败");
    }

    @Test
    void emptyValuesAndSignExcluded() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("a", "1");
        params.put("b", "");          // 空值不参与
        params.put("sign", "ignored"); // sign 不参与
        params.put("sign_type", "RSA2"); // sign_type 不参与
        params.put("c", "3");

        assertEquals("a=1&c=3", AlipaySigner.buildSignContent(params));
    }

    @Test
    void missingSignFailsVerify() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("a", "1");
        params.put("sign", "");
        assertFalse(AlipaySigner.verify(params, publicKey()));
    }
}
