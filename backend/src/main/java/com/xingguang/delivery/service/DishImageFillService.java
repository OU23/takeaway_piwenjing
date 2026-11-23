package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xingguang.delivery.config.DeliveryProperties;
import com.xingguang.delivery.entity.Dish;
import com.xingguang.delivery.entity.DishImageJob;
import com.xingguang.delivery.entity.DishImageSourceRecord;
import com.xingguang.delivery.image.DishImageSource;
import com.xingguang.delivery.image.ImageMatcher;
import com.xingguang.delivery.mapper.DishImageJobMapper;
import com.xingguang.delivery.mapper.DishImageSourceMapper;
import com.xingguang.delivery.mapper.DishMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 商品图片自动补全（演示工具，默认关闭）：图源匹配 → 下载校验 → MinIO 转存 → 关联 → 留痕。
 *
 * <p>设计要点：
 * <ul>
 *   <li>批量任务单线程异步执行，批间礼貌延迟，进度落 dish_image_job；</li>
 *   <li>只处理 image 为空或 grad-* 的商品（force=true 才覆盖），天然可重入；</li>
 *   <li>网络类失败指数退避重试，校验失败直接换候选；失败不阻断整批；</li>
 *   <li>每张落库图都在 dish_image_source 留痕，可反查来源/作者/许可。</li>
 * </ul>
 */
@Service
public class DishImageFillService {

    private static final Logger log = LoggerFactory.getLogger(DishImageFillService.class);

    private final DeliveryProperties props;
    private final DishMapper dishMapper;
    private final ObjectStorageService storage;
    private final DishImageSourceMapper sourceMapper;
    private final DishImageJobMapper jobMapper;
    private final ImageMatcher matcher;
    private final List<DishImageSource> sources;
    private final ObjectMapper json = new ObjectMapper();

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /** 协作式取消标志：jobId -> canceled */
    private final Map<Long, AtomicBoolean> cancelFlags = new HashMap<>();

    public DishImageFillService(DeliveryProperties props, DishMapper dishMapper,
                                ObjectStorageService storage, DishImageSourceMapper sourceMapper,
                                DishImageJobMapper jobMapper, ImageMatcher matcher,
                                List<DishImageSource> sources) {
        this.props = props;
        this.dishMapper = dishMapper;
        this.storage = storage;
        this.sourceMapper = sourceMapper;
        this.jobMapper = jobMapper;
        this.matcher = matcher;
        this.sources = sources;
    }

    /** 按配置的源名取可用源；没配或不可用返回 null */
    private DishImageSource activeSource() {
        String want = props.getDishImage().getSource();
        return sources.stream()
                .filter(s -> s.name().equalsIgnoreCase(want))
                .filter(DishImageSource::available)
                .findFirst().orElse(null);
    }

    /** 提交异步批量任务，返回 jobId */
    public long start(boolean dryRun, boolean force) {
        DeliveryProperties.DishImage cfg = props.getDishImage();
        if (!cfg.isEnabled()) {
            throw new IllegalStateException("商品图片补全未启用（XG_DISH_IMAGE_ENABLED）");
        }
        if (activeSource() == null) {
            throw new IllegalStateException("图源不可用：" + cfg.getSource() + "（检查凭据或开关）");
        }

        DishImageJob job = new DishImageJob();
        job.setSource(cfg.getSource().toUpperCase());
        job.setStatus("RUNNING");
        job.setDryRun(dryRun ? 1 : 0);
        job.setCreatedAt(LocalDateTime.now());
        job.setTotal(0); job.setDone(0); job.setSuccess(0); job.setFailed(0); job.setSkipped(0);
        jobMapper.insert(job);

        AtomicBoolean flag = new AtomicBoolean(false);
        cancelFlags.put(job.getId(), flag);
        // 异步执行；演示工具单线程即可，避免打爆图源
        new Thread(() -> run(job.getId(), dryRun, force, flag), "dish-image-fill-" + job.getId()).start();
        return job.getId();
    }

    /** 请求取消任务（每批之间检查） */
    public void cancel(long jobId) {
        AtomicBoolean flag = cancelFlags.get(jobId);
        if (flag != null) {
            flag.set(true);
        }
    }

    /** 任务进度 */
    public DishImageJob progress(long jobId) {
        return jobMapper.selectById(jobId);
    }

    /** 最近一次任务 */
    public DishImageJob latest() {
        return jobMapper.selectOne(Wrappers.<DishImageJob>lambdaQuery()
                .orderByDesc(DishImageJob::getCreatedAt).last("limit 1"));
    }

    /** 某商品图片的来源留痕 */
    public List<DishImageSourceRecord> sourceOf(long dishId) {
        return sourceMapper.selectList(Wrappers.<DishImageSourceRecord>lambdaQuery()
                .eq(DishImageSourceRecord::getDishId, dishId)
                .orderByDesc(DishImageSourceRecord::getCreatedAt));
    }

    /**
     * 以主键增量更新任务字段，避免「先 select 再 update」在并发查询进度时产生覆盖竞态。
     * 只在方法内部使用，任务状态字段始终以这里写入的为准。
     */
    private void updateJob(long jobId, String status, Integer total, Integer done,
                           Integer success, Integer failed, Integer skipped, String errors,
                           LocalDateTime finishedAt) {
        DishImageJob j = new DishImageJob();
        j.setId(jobId);
        if (status != null) j.setStatus(status);
        if (total != null) j.setTotal(total);
        if (done != null) j.setDone(done);
        if (success != null) j.setSuccess(success);
        if (failed != null) j.setFailed(failed);
        if (skipped != null) j.setSkipped(skipped);
        if (errors != null) j.setErrors(errors);
        if (finishedAt != null) j.setFinishedAt(finishedAt);
        jobMapper.updateById(j);
    }

    /** 包级可见：允许同包单测直接驱动异常路径 */
    void run(long jobId, boolean dryRun, boolean force, AtomicBoolean canceled) {
        List<Map<String, Object>> errors = new ArrayList<>();
        int done = 0, success = 0, failed = 0, skipped = 0, total = 0;
        try {
            DeliveryProperties.DishImage cfg = props.getDishImage();
            DishImageSource source = activeSource();
            if (source == null) {
                throw new IllegalStateException("图源在运行期不可用：" + cfg.getSource());
            }
            List<Dish> all = dishMapper.selectList(Wrappers.<Dish>lambdaQuery().orderByAsc(Dish::getId));
            List<Dish> targets = new ArrayList<>();
            for (Dish d : all) {
                if (force || d.getImage() == null || d.getImage().isBlank() || d.getImage().startsWith("grad-")) {
                    targets.add(d);
                }
            }
            total = targets.size();
            updateJob(jobId, "RUNNING", total, 0, 0, 0, 0, null, null);

            int batchSize = Math.max(1, cfg.getBatchSize());
            for (int i = 0; i < targets.size(); i++) {
                if (canceled.get()) {
                    break;
                }
                Dish d = targets.get(i);
                done++;
                try {
                    FillResult r = fillOne(d, source, dryRun, cfg);
                    if (r == FillResult.OK) success++; else skipped++;
                } catch (Exception e) {
                    failed++;
                    Map<String, Object> err = new LinkedHashMap<>();
                    err.put("dishId", d.getId());
                    err.put("name", d.getName());
                    err.put("reason", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                    errors.add(err);
                    log.warn("[商品补图] 失败 dishId={} name={} err={}", d.getId(), d.getName(), e.getMessage());
                }
                // 每条都回写进度，前端轮询可见实时推进
                updateJob(jobId, "RUNNING", total, done, success, failed, skipped, null, null);

                // 批间礼貌延迟
                if (i % batchSize == batchSize - 1 && cfg.getRequestDelayMs() > 0) {
                    try { Thread.sleep(cfg.getRequestDelayMs()); }
                    catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                }
            }
            String finalStatus = canceled.get() ? "CANCELED" : "DONE";
            updateJob(jobId, finalStatus, null, done, success, failed, skipped,
                    toJson(errors), LocalDateTime.now());
            log.info("[商品补图] 任务完成 jobId={} status={} total={} ok={} skip={} fail={}",
                    jobId, finalStatus, total, success, skipped, failed);
        } catch (Throwable t) {
            // 循环外异常（DB 不可用 / 选源失效 / OOM 等）必须落 FAILED，
            // 否则任务永久停在 RUNNING，前端轮询永远转圈。
            failed++;
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("phase", "TASK");
            err.put("reason", t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
            errors.add(err);
            try {
                updateJob(jobId, "FAILED", total, done, success, failed, skipped,
                        toJson(errors), LocalDateTime.now());
            } catch (Exception updateErr) {
                log.error("[商品补图] 任务失败且状态落库失败 jobId={} err={}", jobId, updateErr.getMessage());
            }
            log.error("[商品补图] 任务异常终止 jobId={}", jobId, t);
        } finally {
            cancelFlags.remove(jobId);
        }
    }

    /** 失败明细序列化，任何异常都退化为合法 JSON 数组 */
    private String toJson(List<Map<String, Object>> errors) {
        try { return json.writeValueAsString(errors); }
        catch (Exception e) { return "[]"; }
    }

    private enum FillResult { OK, SKIP }

    /** 单个商品：关键词 → 搜索 → 打分 → 下载校验 → 上传 → 关联 → 留痕 */
    private FillResult fillOne(Dish dish, DishImageSource source, boolean dryRun,
                               DeliveryProperties.DishImage cfg) throws Exception {
        String keyword = matcher.keyword(dish.getName(), null);
        List<DishImageSource.ImageCandidate> candidates = source.search(keyword, 5);
        if (candidates.isEmpty()) {
            return FillResult.SKIP;
        }

        // 本地种子源的对象键是 UUID，标题无语义；直接按序取一张（source 已声明是演示素材）
        List<DishImageSource.ImageCandidate> ranked;
        if ("LOCAL_SEED".equalsIgnoreCase(source.name())) {
            ranked = candidates;
        } else {
            ranked = candidates.stream()
                    .map(c -> Map.entry(matcher.score(keyword, c, cfg.getMinWidth()), c))
                    .filter(e -> e.getKey() >= cfg.getMinScore())
                    .sorted(Comparator.<Map.Entry<Double, DishImageSource.ImageCandidate>>comparingDouble(Map.Entry::getKey).reversed())
                    .map(Map.Entry::getValue)
                    .toList();
            if (ranked.isEmpty()) {
                return FillResult.SKIP;
            }
        }

        Exception lastErr = null;
        for (DishImageSource.ImageCandidate c : ranked) {
            try {
                ImageData data = downloadWithRetry(c, cfg);
                if (dryRun) {
                    log.info("[商品补图][dryRun] dishId={} keyword={} candidate={}", dish.getId(), keyword, c.url());
                    return FillResult.OK;
                }
                String ext = data.contentType().equals("image/png") ? "png" : "jpg";
                String objectKey = "dish/" + java.time.LocalDate.now().format(
                        java.time.format.DateTimeFormatter.ofPattern("yyyyMM")) + "/"
                        + UUID.randomUUID().toString().replace("-", "") + "." + ext;
                try (InputStream in = new ByteArrayInputStream(data.bytes())) {
                    storage.putSeed(objectKey, in, data.bytes().length);
                }
                dish.setImage(objectKey);
                dishMapper.updateById(dish);
                saveSource(dish.getId(), objectKey, c);
                return FillResult.OK;
            } catch (Exception e) {
                lastErr = e;
                // 校验失败换下一张候选
            }
        }
        throw new IllegalStateException("候选图片均不可用：" + (lastErr == null ? "无" : lastErr.getMessage()));
    }

    /** 下载候选图：网络类失败指数退避重试，校验失败不重试 */
    private ImageData downloadWithRetry(DishImageSource.ImageCandidate c,
                                        DeliveryProperties.DishImage cfg) throws Exception {
        int maxRetry = Math.max(1, cfg.getMaxRetry());
        Exception lastErr = null;
        for (int attempt = 0; attempt <= maxRetry; attempt++) {
            try {
                byte[] bytes;
                if (c.url().startsWith("classpath:")) {
                    ClassPathResource res = new ClassPathResource(c.url().substring("classpath:".length()));
                    bytes = res.getInputStream().readAllBytes();
                } else {
                    HttpRequest req = HttpRequest.newBuilder(URI.create(c.url()))
                            .timeout(Duration.ofSeconds(15)).GET().build();
                    HttpResponse<byte[]> resp = http.send(req, HttpResponse.BodyHandlers.ofByteArray());
                    if (resp.statusCode() == 429) {
                        throw new IllegalStateException("图源限流 429");
                    }
                    if (resp.statusCode() >= 500) {
                        throw new IllegalStateException("图源服务端错误 " + resp.statusCode());
                    }
                    if (resp.statusCode() != 200) {
                        throw new IllegalArgumentException("图片下载失败 HTTP " + resp.statusCode());
                    }
                    bytes = resp.body();
                }
                return validate(bytes);
            } catch (IllegalArgumentException e) {
                // 校验类失败（类型/大小/尺寸）不重试，直接换候选
                throw e;
            } catch (Exception e) {
                lastErr = e;
                if (attempt < maxRetry) {
                    long waitMs = 1000L << attempt; // 1s / 2s / 4s
                    try { Thread.sleep(waitMs); }
                    catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                }
            }
        }
        throw new IllegalStateException("下载重试耗尽：" + (lastErr == null ? "未知" : lastErr.getMessage()));
    }

    /** 类型/大小/尺寸校验；用 JDK ImageIO 解码取宽度 */
    private ImageData validate(byte[] bytes) throws Exception {
        if (bytes.length == 0 || bytes.length > props.getDishImage().getMaxBytes()) {
            throw new IllegalArgumentException("图片为空或超过 5MB");
        }
        String contentType;
        if (bytes.length > 3 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8) {
            contentType = "image/jpeg";
        } else if (bytes.length > 8 && (bytes[0] & 0xff) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') {
            contentType = "image/png";
        } else {
            throw new IllegalArgumentException("仅支持 JPG / PNG");
        }
        java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new ByteArrayInputStream(bytes));
        if (img == null || img.getWidth() < props.getDishImage().getMinWidth()) {
            throw new IllegalArgumentException("图片宽度不足 " + props.getDishImage().getMinWidth() + "px");
        }
        return new ImageData(bytes, contentType);
    }

    private record ImageData(byte[] bytes, String contentType) {
    }

    private void saveSource(long dishId, String objectKey, DishImageSource.ImageCandidate c) {
        DishImageSourceRecord rec = new DishImageSourceRecord();
        rec.setDishId(dishId);
        rec.setObjectKey(objectKey);
        rec.setSourceName(c.license() == null ? "LOCAL_SEED" : sourceNameOf(c));
        rec.setSourceUrl(c.url());
        rec.setSourcePage(c.sourcePage());
        rec.setAuthor(c.author());
        rec.setLicense(c.license());
        rec.setCreatedAt(LocalDateTime.now());
        sourceMapper.insert(rec);
    }

    /** license=LOCAL_DEMO 视为本地源，其余用配置的源名 */
    private String sourceNameOf(DishImageSource.ImageCandidate c) {
        return "LOCAL_DEMO".equals(c.license()) ? "LOCAL_SEED" : props.getDishImage().getSource().toUpperCase();
    }
}
