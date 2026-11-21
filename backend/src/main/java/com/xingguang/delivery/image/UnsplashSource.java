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

/**
 * Unsplash 网络图源（推荐网络源，需 API key）。
 *
 * <p>调用 {@code GET https://api.unsplash.com/search/photos}，
 * 解析 results[] 为候选图。accessKey 由 XG_UNSPLASH_ACCESS_KEY 注入，
 * 未配置时 {@link #available()} 返回 false，批量任务不会启用该源。
 *
 * <p>许可：Unsplash License（可免费商用，建议保留作者署名）。
 * 本实现只负责给出候选与元信息，下载/校验/上传/留痕由 DishImageFillService 统一处理。
 */
@Component
public class UnsplashSource implements DishImageSource {

    private static final Logger log = LoggerFactory.getLogger(UnsplashSource.class);
    private static final String API = "https://api.unsplash.com/search/photos";

    private final DeliveryProperties props;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();

    public UnsplashSource(DeliveryProperties props) {
        this.props = props;
    }

    @Override
    public String name() {
        return "UNSPLASH";
    }

    @Override
    public boolean available() {
        String key = props.getDishImage().getUnsplashAccessKey();
        return key != null && !key.isBlank();
    }

    @Override
    public List<ImageCandidate> search(String keyword, int limit) {
        List<ImageCandidate> out = new ArrayList<>();
        if (!available()) {
            return out;
        }
        String url = API + "?query=" + URLEncoder.encode(keyword, StandardCharsets.UTF_8)
                + "&per_page=" + Math.min(Math.max(limit, 1), 20);
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .header("Accept", "application/json")
                    .header("Authorization", "Client-ID " + props.getDishImage().getUnsplashAccessKey())
                    .timeout(Duration.ofSeconds(15)).GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                log.warn("[Unsplash图源] API 返回 {}：{}", resp.statusCode(), resp.body().substring(0, Math.min(120, resp.body().length())));
                return out;
            }
            return parseResults(resp.body(), keyword);
        } catch (Exception e) {
            log.warn("[Unsplash图源] 搜索失败 keyword={} err={}", keyword, e.getMessage());
        }
        return out;
    }

    /** 供单测使用的解析逻辑：把一个 Unsplash results[] JSON 转为候选列表 */
    List<ImageCandidate> parseResults(String jsonBody, String fallbackKeyword) {
        List<ImageCandidate> out = new ArrayList<>();
        try {
            JsonNode results = json.readTree(jsonBody).path("results");
            for (JsonNode item : results) {
                String imageUrl = item.path("urls").path("regular").asText(null);
                if (imageUrl == null || imageUrl.isBlank()) continue;
                out.add(new ImageCandidate(
                        imageUrl,
                        item.path("alt_description").asText(item.path("description").asText(fallbackKeyword)),
                        item.path("user").path("name").asText(null),
                        "UNSPLASH_LICENSE",
                        item.path("user").path("links").path("html").asText(null),
                        item.path("width").asInt(0),
                        item.path("height").asInt(0)
                ));
            }
        } catch (Exception e) {
            log.warn("[Unsplash图源] 解析失败：{}", e.getMessage());
        }
        return out;
    }
}
