package com.xingguang.delivery.pay;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xingguang.delivery.config.DeliveryProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.TreeMap;

/**
 * 支付宝网关 HTTP 客户端（仅实现轮询兜底所需的 {@code alipay.trade.query}）。
 *
 * <p>不引入 alipay-sdk，用 JDK HttpClient 直发表单请求。
 * 沙箱查询响应用 HTTPS 传输；<b>响应验签是生产环境必须补上的项</b>（见联调文档「生产差距」），
 * 本地演示阶段先以「金额一致 + settleIfWait 幂等 + 订单状态机」保证结算安全。
 */
@Component
public class AlipayGateway {

    private static final Logger log = LoggerFactory.getLogger(AlipayGateway.class);

    /** trade.query 的处理结果 */
    public record TradeStatus(String status, String tradeNo, String rawCode, String rawMessage) {
        public boolean isSuccess() {
            return "TRADE_SUCCESS".equals(status) || "TRADE_FINISHED".equals(status);
        }
    }

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final DeliveryProperties props;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public AlipayGateway(DeliveryProperties props) {
        this.props = props;
    }

    /**
     * 查询支付单在支付宝侧的交易状态。
     *
     * @return 状态记录；交易不存在时 status=NOT_EXIST（沙箱内用户未付款即查常见）
     */
    public TradeStatus queryTrade(String payNo) {
        DeliveryProperties.Alipay cfg = props.getAlipay();
        if (!cfg.ready()) {
            throw new IllegalStateException("支付宝沙箱未配置，无法发起 trade.query");
        }

        TreeMap<String, String> params = new TreeMap<>();
        params.put("app_id", cfg.getAppId());
        params.put("method", "alipay.trade.query");
        params.put("format", "json");
        params.put("charset", "utf-8");
        params.put("sign_type", "RSA2");
        params.put("timestamp", LocalDateTime.now().format(TS));
        params.put("version", "1.0");
        params.put("biz_content", "{\"out_trade_no\":\"" + payNo + "\"}");
        params.put("sign", AlipaySigner.sign(params, cfg.getAppPrivateKey()));

        StringBuilder form = new StringBuilder();
        for (var e : params.entrySet()) {
            if (form.length() > 0) {
                form.append('&');
            }
            form.append(e.getKey()).append('=')
                    .append(URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8));
        }

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(cfg.getGateway()))
                    .header("Content-Type", "application/x-www-form-urlencoded;charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(form.toString()))
                    .timeout(Duration.ofSeconds(15))
                    .build();
            HttpResponse<String> resp = http.send(request, HttpResponse.BodyHandlers.ofString());

            JsonNode root = mapper.readTree(resp.body());
            JsonNode node = root.get("alipay_trade_query_response");
            if (node == null || node.get("code") == null) {
                log.warn("[支付宝查询] 响应缺 alipay_trade_query_response 节点 payNo={} body={}", payNo, resp.body());
                return new TradeStatus("UNKNOWN", null, "PARSE_ERROR", "响应结构异常");
            }
            String code = node.path("code").asText();
            if (!"10000".equals(code)) {
                // ACQ.TRADE_NOT_EXIST = 买家未支付；其余业务错误如实带回
                String status = "ACQ.TRADE_NOT_EXIST".equals(node.path("sub_code").asText())
                        ? "NOT_EXIST" : "UNKNOWN";
                return new TradeStatus(status, null, code, node.path("sub_msg").asText());
            }
            return new TradeStatus(node.path("trade_status").asText(),
                    node.path("trade_no").asText(null), code, "ok");
        } catch (Exception e) {
            log.warn("[支付宝查询] 请求失败 payNo={} err={}", payNo, e.getMessage());
            return new TradeStatus("UNKNOWN", null, "NETWORK", e.getMessage());
        }
    }
}
