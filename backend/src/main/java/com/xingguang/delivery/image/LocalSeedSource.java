package com.xingguang.delivery.image;

import com.xingguang.delivery.config.DeliveryProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 本地种子图源：从随 jar 发布的 seed-images/dish/** 中按关键词匹配。
 *
 * <p>零网络依赖，默认图源。图片是项目自带演示素材，来源标记为 LOCAL_SEED。
 * 通过读取 manifest.txt 得到对象键清单（与 SeedImageInitializer 共用同一清单）。
 */
@Component
public class LocalSeedSource implements DishImageSource {

    private static final Logger log = LoggerFactory.getLogger(LocalSeedSource.class);
    private static final String PREFIX = "seed-images/";
    private static final String DISH_PREFIX = "dish/";

    private final DeliveryProperties props;

    public LocalSeedSource(DeliveryProperties props) {
        this.props = props;
    }

    @Override
    public String name() {
        return "LOCAL_SEED";
    }

    @Override
    public boolean available() {
        return new ClassPathResource(PREFIX + "manifest.txt").exists();
    }

    @Override
    public List<ImageCandidate> search(String keyword, int limit) {
        List<ImageCandidate> out = new ArrayList<>();
        ClassPathResource manifest = new ClassPathResource(PREFIX + "manifest.txt");
        try (InputStream in = manifest.getInputStream();
             BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null && out.size() < limit) {
                String key = line.trim();
                if (!key.startsWith(DISH_PREFIX)) {
                    continue;
                }
                String file = key.substring(key.lastIndexOf('/') + 1);
                // 本地种子图的标题就是对象键；打分时按文件名与关键词做包含匹配
                out.add(new ImageCandidate(
                        "classpath:" + PREFIX + key,
                        file,
                        "数创星光演示素材库",
                        "LOCAL_DEMO",
                        "seed-images/" + key,
                        props.getDishImage().getMinWidth(),
                        props.getDishImage().getMinWidth()
                ));
            }
        } catch (Exception e) {
            log.warn("[本地图源] 读取清单失败：{}", e.getMessage());
        }
        return out;
    }
}
