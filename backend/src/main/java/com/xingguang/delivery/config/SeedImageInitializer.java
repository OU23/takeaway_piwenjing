package com.xingguang.delivery.config;

import com.xingguang.delivery.service.ObjectStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 演示图片 seed：后端启动时把随代码发布的图片补齐到 MinIO，缺失才上传，已存在则跳过。
 *
 * <p>为什么需要它：{@code minio-data/} 被 gitignore，新环境 / 重置数据后桶里没有对象，
 * 而 data.sql + migration-seed-images.sql 里已写入真实对象键——若不再上传图片，
 * 页面就会 404。这一步在应用启动时自动完成，开发 / 演示环境无需手动补传。
 *
 * <p>安全边界：只在 OSS 配置就绪时运行；MinIO 不可用时整批跳过（不阻断后端启动），
 * 只打 warn 日志。manifest 是随 jar 发布的固定清单，不接受外部输入。
 */
@Component
public class SeedImageInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedImageInitializer.class);

    private static final String PREFIX = "seed-images/";
    private static final String MANIFEST = PREFIX + "manifest.txt";

    private final ObjectStorageService storage;

    public SeedImageInitializer(ObjectStorageService storage) {
        this.storage = storage;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!storage.ready()) {
            log.info("[演示图片seed] 对象存储未配置，跳过（图片将保持 grad 占位）");
            return;
        }
        ClassPathResource manifest = new ClassPathResource(MANIFEST);
        if (!manifest.exists()) {
            log.warn("[演示图片seed] 缺少 {}，跳过", MANIFEST);
            return;
        }

        List<String> keys = new ArrayList<>();
        try (InputStream in = manifest.getInputStream();
             BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String key = line.trim();
                if (!key.isEmpty() && !key.startsWith("#")) {
                    keys.add(key);
                }
            }
        } catch (Exception e) {
            log.warn("[演示图片seed] 读取清单失败：{}", e.getMessage());
            return;
        }

        // 先探一次连通性：MinIO 未起时别让 91 个对象各报一次连接拒绝
        try {
            storage.exists(keys.isEmpty() ? "__seed_probe__" : keys.get(0));
        } catch (Exception e) {
            log.warn("[演示图片seed] MinIO 不可用，跳过（{} 个对象待补）：{}", keys.size(), e.getMessage());
            return;
        }

        int uploaded = 0;
        int skipped = 0;
        int failed = 0;
        for (String key : keys) {
            ClassPathResource img = new ClassPathResource(PREFIX + key);
            if (!img.exists()) {
                log.warn("[演示图片seed] 资源缺失：{}", key);
                failed++;
                continue;
            }
            try {
                if (storage.exists(key)) {
                    skipped++;
                    continue;
                }
                try (InputStream in = img.getInputStream()) {
                    storage.putSeed(key, in, img.contentLength());
                }
                uploaded++;
            } catch (Exception e) {
                log.warn("[演示图片seed] 补传失败 {}：{}", key, e.getMessage());
                failed++;
            }
        }
        log.info("[演示图片seed] 完成：补传 {} / 已存在 {} / 失败 {}（共 {}）",
                uploaded, skipped, failed, keys.size());
    }
}
