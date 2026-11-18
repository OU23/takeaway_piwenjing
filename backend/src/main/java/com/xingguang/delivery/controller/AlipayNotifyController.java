package com.xingguang.delivery.controller;

import com.xingguang.delivery.config.DeliveryProperties;
import com.xingguang.delivery.pay.AlipaySigner;
import com.xingguang.delivery.service.PayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 支付宝异步通知接收端（真实渠道专用，与模拟渠道的 {@code /pay/notify} 契约不兼容）。
 *
 * <p>支付宝契约要点（官方文档「异步通知」）：
 * <ul>
 *   <li>POST form 表单，含 sign / sign_type / trade_status / out_trade_no / total_amount 等；</li>
 *   <li>验签规则：除 sign、sign_type 外按 key 排序拼串，用<b>支付宝公钥</b> RSA2 验证；</li>
 *   <li>处理成功必须返回纯文本 {@code success}（四个字符，无 JSON 包裹），否则支付宝按
 *       4m/10m/10m/1h/2h/6h/15h 间隔重发，最多 8 次。</li>
 * </ul>
 *
 * <p>安全顺序：先验签 → 再查支付单 → 再比金额 → 最后幂等结算；
 * 任何一步失败只记日志并返回 failure，<b>不抛 500 之外的细节</b>给渠道。
 */
@RestController
@RequestMapping("/api/v1/pay")
@Tag(name = "支付宝异步通知")
public class AlipayNotifyController {

    private static final Logger log = LoggerFactory.getLogger(AlipayNotifyController.class);

    private final PayService payService;
    private final DeliveryProperties props;

    public AlipayNotifyController(PayService payService, DeliveryProperties props) {
        this.payService = payService;
        this.props = props;
    }

    @Operation(summary = "支付宝异步通知（仅支付宝服务器可调）",
            description = "RSA2 验签 + app_id/金额/交易状态三重校验 + settleIfWait 幂等结算。"
                    + "处理成功返回纯文本 success，否则支付宝将按官方退避策略重发。")
    @PostMapping(value = "/notify/alipay", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public String onAlipayNotify(@RequestParam Map<String, String> params) {
        String payNo = params.getOrDefault("out_trade_no", "");
        try {
            // 1. 验签：任何字段被篡改（含金额）都会失败，这一步挡掉绝大多数伪造请求
            if (!AlipaySigner.verify(params, props.getAlipay().getAlipayPublicKey())) {
                log.warn("[支付宝通知拒收] 验签失败 payNo={} sign={}", payNo, params.get("sign"));
                return "failure";
            }

            // 2. app_id 必须是本应用的，防止其它应用（甚至其它环境）的合法通知串单
            String expectedAppId = props.getAlipay().getAppId();
            if (expectedAppId == null || !expectedAppId.equals(params.get("app_id"))) {
                log.warn("[支付宝通知拒收] app_id 不匹配 payNo={} got={}", payNo, params.get("app_id"));
                return "failure";
            }

            // 3. 交易状态：只有两个终态算支付成功；WAIT_BUYER_PAY 等返回 success 让支付宝停止重发
            String tradeStatus = params.getOrDefault("trade_status", "");
            if (!"TRADE_SUCCESS".equals(tradeStatus) && !"TRADE_FINISHED".equals(tradeStatus)) {
                log.info("[支付宝通知] 非成功终态，忽略 payNo={} trade_status={}", payNo, tradeStatus);
                return "success";
            }

            // 4. 支付单必须存在
            var payment = payService.byPayNo(payNo);
            if (payment == null) {
                log.warn("[支付宝通知拒收] 支付单不存在 payNo={}", payNo);
                return "failure";
            }

            // 5. 金额比对：渠道报文是「元」，支付单是「分」，换算后必须完全一致（防调价后旧通知误结算）
            BigDecimal notifyAmount = new BigDecimal(params.getOrDefault("total_amount", "0"));
            long notifyFen = notifyAmount.movePointRight(2).longValueExact();
            if (notifyFen != payment.getAmount().longValue()) {
                log.warn("[支付宝通知拒收] 金额不一致 payNo={} 报文{}分 支付单{}分",
                        payNo, notifyFen, payment.getAmount());
                return "failure";
            }

            // 6. 幂等结算：settleIfWait 抢不到就说明已结算过，重复通知直接 success
            payService.settleExternal(payNo, params.getOrDefault("trade_no", ""));
            log.info("[支付宝通知] 结算完成 payNo={} trade_no={}", payNo, params.get("trade_no"));
            return "success";
        } catch (Exception e) {
            log.error("[支付宝通知处理异常] payNo={} err={}", payNo, e.getMessage(), e);
            return "failure";
        }
    }
}
