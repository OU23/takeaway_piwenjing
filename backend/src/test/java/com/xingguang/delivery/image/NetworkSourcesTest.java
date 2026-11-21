package com.xingguang.delivery.image;

import com.xingguang.delivery.config.DeliveryProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 网络图源单测：Unsplash JSON 解析与 Bing HTML 解析（不依赖真实网络）。 */
class NetworkSourcesTest {

    private final DeliveryProperties props = new DeliveryProperties();
    private final UnsplashSource unsplash = new UnsplashSource(props);
    private final BingDemoSource bing = new BingDemoSource(props);

    @Test
    void unsplashNotAvailableWithoutKey() {
        assertFalse(unsplash.available(), "未配置 accessKey 时网络源不可用");
    }

    @Test
    void unsplashParsesResults() {
        String body = """
                {"total":1,"results":[{
                  "width":2400,"height":1600,
                  "description":"croissant on table",
                  "alt_description":"fresh croissant",
                  "urls":{"regular":"https://images.unsplash.com/photo-123?w=1080"},
                  "user":{"name":"Alice","links":{"html":"https://unsplash.com/@alice"}}
                }]}
                """;
        List<DishImageSource.ImageCandidate> out = unsplash.parseResults(body, "croissant");
        assertEquals(1, out.size());
        var c = out.get(0);
        assertEquals("https://images.unsplash.com/photo-123?w=1080", c.url());
        assertEquals("fresh croissant", c.title());
        assertEquals("Alice", c.author());
        assertEquals("UNSPLASH_LICENSE", c.license());
        assertEquals(2400, c.width());
    }

    @Test
    void bingRequiresExplicitOptIn() {
        assertFalse(bing.available(), "未显式开启时 Bing 演示源不可用（版权保护）");
        props.getDishImage().setAllowBingDemo(true);
        assertTrue(bing.available());
    }

    @Test
    void bingParsesMAttribute() {
        String html = """
                <html><body>
                <a class="iusc" m="{&quot;murl&quot;:&quot;https://img.example/cake.jpg&quot;,&quot;t&quot;:&quot;cheesecake&quot;,&quot;purl&quot;:&quot;https://page.example/1&quot;,&quot;mw&quot;:1200,&quot;mh&quot;:800}">x</a>
                <a class="iusc" m="{&quot;murl&quot;:&quot;https://img.example/coffee.jpg&quot;,&quot;t&quot;:&quot;latte&quot;}">y</a>
                </body></html>
                """;
        List<DishImageSource.ImageCandidate> out = bing.parseHtml(html, 5);
        assertEquals(2, out.size());
        assertEquals("https://img.example/cake.jpg", out.get(0).url());
        assertEquals("cheesecake", out.get(0).title());
        assertEquals("https://page.example/1", out.get(0).sourcePage());
        assertEquals("BING_DEMO_ALL_RIGHTS_RESERVED", out.get(0).license());
    }

    @Test
    void bingHandlesEmptyShellPage() {
        assertTrue(bing.parseHtml("<html><body>async loading...</body></html>", 5).isEmpty(),
                "异步壳页面应返回空候选而非抛错");
    }
}
