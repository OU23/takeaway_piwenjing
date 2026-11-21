package com.xingguang.delivery.image;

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
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bing 图片搜索图源 —— <b>仅限本地测试 / 演示 / 作业评审，不得商用或对外发布</b>。
 *
 * <p>抓取结果版权归原作者所有。必须显式设置 {@code XG_DISH_IMAGE_ALLOW_BING=true}
 * 才会 {@link #available()} 返回 true（防止误把演示抓图当正式素材）。
 *
 * <p>解析标准 Bing 图片页的 {@code m="{...}"} JSON 属性（字段 murl / turl / purl / t），
 * 兼容 HTML 实体转义。当前环境若返回异步壳页面（无 murl），返回空候选，
 * 批量任务按 SKIP 处理，不阻断整批。
 */
@Component
public class BingDemoSource implements DishImageSource {

    private static final Logger log = LoggerFactory.getLogger(BingDemoSource.class);
    /**
     * 实测（2026-11-21，两个关键坑）：
     * 1) cn.bing.com 会重定向且返回 JS 异步空壳（无 murl）；www 站带 setlang=en&cc=US 才返回标准结构；
     * 2) Bing 对查询参数顺序敏感——q 必须在最前面，放最后会拿到空壳页。
     * 正确形式：https://www.bing.com/images/search?q=xxx&setlang=en&cc=US&form=HDRSC3
     */
    private static final String SEARCH_HEAD = "https://www.bing.com/images/search?q=";
    private static final String SEARCH_TAIL = "&setlang=en&cc=US&form=HDRSC3";
    private static final Pattern M_ATTR = Pattern.compile("m=\"(\\{[^\"]*?\\})\"", Pattern.DOTALL);
    private static final Pattern MURL = Pattern.compile("\"murl\"\\s*:\\s*\"([^\"]+)\"");

    private final DeliveryProperties props;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    public BingDemoSource(DeliveryProperties props) {
        this.props = props;
    }

    @Override
    public String name() {
        return "BING_DEMO";
    }

    @Override
    public boolean available() {
        return props.getDishImage().isAllowBingDemo();
    }

    @Override
    public List<ImageCandidate> search(String keyword, int limit) {
        List<ImageCandidate> out = new ArrayList<>();
        if (!available()) {
            log.warn("[Bing演示图源] 未显式开启 XG_DISH_IMAGE_ALLOW_BING，拒绝搜索（版权保护）");
            return out;
        }
        String url = SEARCH_HEAD + URLEncoder.encode(keyword, StandardCharsets.UTF_8) + SEARCH_TAIL;
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                    .timeout(Duration.ofSeconds(15)).GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                log.warn("[Bing演示图源] 搜索返回 {} keyword={}", resp.statusCode(), keyword);
                return out;
            }
            return parseHtml(resp.body(), limit);
        } catch (Exception e) {
            log.warn("[Bing演示图源] 搜索失败 keyword={} err={}", keyword, e.getMessage());
            return out;
        }
    }

    /** 解析 Bing 图片页 HTML，提取 murl / purl / 标题；供单测直接调用 */
    List<ImageCandidate> parseHtml(String html, int limit) {
        List<ImageCandidate> out = new ArrayList<>();
        Matcher am = M_ATTR.matcher(html);
        while (am.find() && out.size() < limit) {
            String raw = decodeEntities(am.group(1));
            try {
                JsonNode node = json.readTree(raw);
                String murl = node.path("murl").asText(null);
                if (murl == null || murl.isBlank()) {
                    continue;
                }
                String purl = node.path("purl").asText(null);
                String title = node.path("t").asText("");
                out.add(new ImageCandidate(
                        murl,
                        title,
                        null,
                        "BING_DEMO_ALL_RIGHTS_RESERVED",
                        purl,
                        node.path("mw").asInt(0),
                        node.path("mh").asInt(0)
                ));
            } catch (Exception ignored) {
                // 单个 m 属性不是 JSON（如 CSS matrix），跳过
            }
        }
        // 兜底：整页直接找 murl（部分版本把 JSON 放在脚本里而非 m 属性）
        if (out.isEmpty()) {
            Matcher um = MURL.matcher(html);
            while (um.find() && out.size() < limit) {
                String murl = decodeEntities(um.group(1));
                if (murl.startsWith("http")) {
                    out.add(new ImageCandidate(murl, "", null,
                            "BING_DEMO_ALL_RIGHTS_RESERVED", null, 0, 0));
                }
            }
        }
        if (out.isEmpty()) {
            log.info("[Bing演示图源] 页面未解析到图片候选（可能为异步壳页面或地区限制）");
        }
        return out;
    }

    private String decodeEntities(String s) {
        return s.replace("&quot;", "\"").replace("&amp;", "&")
                .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">");
    }
}
