package com.xingguang.delivery.image;

import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 图片与菜品的匹配打分：菜名清洗 → 关键词映射 → 候选打分。
 *
 * <p>刻意做得简单可解释：不引入分词/向量模型，用包含关系 + 字符二元组 Jaccard，
 * 便于在演示环境里复现与调参。阈值以下的候选不返回，宁缺毋滥。
 */
@Component
public class ImageMatcher {

    /** 修饰词：清洗时剔除，避免"招牌红烧牛肉面"匹配不到"牛肉面" */
    private static final List<String> NOISE = List.of(
            "招牌", "秘制", "手工", "低脂", "现烤", "冰鲜", "特惠", "限量", "经典",
            "大份", "小份", "双人", "单人", "新品", "热销", "推荐"
    );

    /** 中文菜名 → 英文检索词（Unsplash 等英文图源用） */
    private static final Map<String, String> EN_MAP = Map.ofEntries(
            Map.entry("牛肉面", "beef noodle soup"),
            Map.entry("拉面", "ramen"),
            Map.entry("奶茶", "milk tea"),
            Map.entry("咖啡", "coffee"),
            Map.entry("拿铁", "latte"),
            Map.entry("沙拉", "salad"),
            Map.entry("可颂", "croissant"),
            Map.entry("吐司", "toast"),
            Map.entry("面包", "bread"),
            Map.entry("蛋糕", "cake"),
            Map.entry("芝士", "cheesecake"),
            Map.entry("炸鸡", "fried chicken"),
            Map.entry("烧烤", "barbecue"),
            Map.entry("烧肉", "yakiniku grilled meat"),
            Map.entry("鲜花", "flower bouquet"),
            Map.entry("玫瑰", "rose bouquet"),
            Map.entry("百合", "lily bouquet"),
            Map.entry("康乃馨", "carnation bouquet"),
            Map.entry("向日葵", "sunflower bouquet"),
            Map.entry("食材", "fresh ingredients")
    );

    /** 清洗菜名：去修饰词、括号、数字与标点，小写化 */
    public String clean(String name) {
        if (name == null) {
            return "";
        }
        String s = name.replaceAll("[（(].*?[）)]", "")
                .replaceAll("[0-9０-９一二三四五六七八九十]+", "")
                .replaceAll("[\\p{Punct}\\p{Zs}、，。·／—_-]", "")
                .toLowerCase(Locale.ROOT);
        for (String w : NOISE) {
            s = s.replace(w, "");
        }
        return s.trim();
    }

    /** 检索关键词：命中中英映射则给英文词，否则给清洗后的中文词 */
    public String keyword(String dishName, String categoryName) {
        String cleaned = clean(dishName);
        for (Map.Entry<String, String> e : EN_MAP.entrySet()) {
            if (cleaned.contains(e.getKey())) {
                return e.getValue();
            }
        }
        String cat = clean(categoryName);
        for (Map.Entry<String, String> e : EN_MAP.entrySet()) {
            if (cat.contains(e.getKey())) {
                return e.getValue();
            }
        }
        return cleaned.isEmpty() ? (categoryName == null ? "food" : clean(categoryName)) : cleaned;
    }

    /**
     * 候选打分 0~1：标题相关性 0.6 + 尺寸 0.2 + 许可与作者各 0.1。
     * 本地种子源的对象键是 UUID，标题相关性天然低——它会因"许可与作者"得 0.2，
     * 因此本地源由调用方直接取第一张（见 DishImageFillService），不走阈值过滤。
     */
    public double score(String keyword, DishImageSource.ImageCandidate c, int minWidth) {
        double titleScore = similarity(keyword, clean(c.title()));
        double sizeScore = (c.width() != null && c.width() >= minWidth) ? 1.0 : 0.0;
        double licenseScore = (c.license() != null && !c.license().isBlank()) ? 1.0 : 0.0;
        double authorScore = (c.author() != null && !c.author().isBlank()) ? 1.0 : 0.0;
        return titleScore * 0.6 + sizeScore * 0.2 + licenseScore * 0.1 + authorScore * 0.1;
    }

    /** 字符二元组 Jaccard + 包含关系加权 */
    private double similarity(String a, String b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        if (a.contains(b) || b.contains(a)) {
            return 1.0;
        }
        Set<String> ga = grams(a);
        Set<String> gb = grams(b);
        if (ga.isEmpty() || gb.isEmpty()) {
            return 0.0;
        }
        Set<String> inter = new HashSet<>(ga);
        inter.retainAll(gb);
        Set<String> union = new HashSet<>(ga);
        union.addAll(gb);
        return (double) inter.size() / union.size();
    }

    private Set<String> grams(String s) {
        Set<String> set = new HashSet<>();
        String v = s.replaceAll("\\s+", "");
        for (int i = 0; i + 2 <= v.length(); i++) {
            set.add(v.substring(i, i + 2));
        }
        if (set.isEmpty() && !v.isEmpty()) {
            set.add(v);
        }
        return set;
    }
}
