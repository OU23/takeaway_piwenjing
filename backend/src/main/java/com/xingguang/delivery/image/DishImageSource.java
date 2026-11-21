package com.xingguang.delivery.image;

import java.util.List;

/**
 * 商品图片来源抽象（可插拔）。
 *
 * <p>实现方只需给出候选图片及其元信息，匹配、下载、上传、留痕由
 * {@link com.xingguang.delivery.service.DishImageFillService} 统一处理。
 */
public interface DishImageSource {

    /** LOCAL_SEED / UNSPLASH / BING_DEMO */
    String name();

    /** 凭据与开关是否满足；不满足时批量任务直接跳过该源 */
    boolean available();

    /** 按关键词搜索候选图，最多 limit 张 */
    List<ImageCandidate> search(String keyword, int limit);

    /** 候选图片及其版权元信息（用于留痕） */
    record ImageCandidate(
            String url,
            String title,
            String author,
            String license,
            String sourcePage,
            Integer width,
            Integer height
    ) {
    }
}
