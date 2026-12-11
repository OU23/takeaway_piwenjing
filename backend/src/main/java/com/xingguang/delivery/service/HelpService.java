package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xingguang.delivery.entity.HelpFaq;
import com.xingguang.delivery.mapper.HelpFaqMapper;
import com.xingguang.delivery.vo.FaqVO;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 帮助中心（SRS 4.10）。
 *
 * <p>FAQ 是内容型数据，分类顺序与中文名在后端集中维护：
 * 返回 categories 时带上每个分类的条数，前端一次请求即可渲染筛选条，
 * 不必先拉全量再自行统计。搜索在内存中完成——FAQ 量级很小（几十条），
 * 比给 question/answer 建全文索引更划算，也便于后续换成运营可配的内容源。
 */
@Service
public class HelpService {

    /** 分类顺序与中文名：与帮助中心的信息结构一致 */
    private static final Map<String, String> CATEGORY_LABELS = new LinkedHashMap<>();

    static {
        CATEGORY_LABELS.put("DELIVERY", "配送");
        CATEGORY_LABELS.put("REFUND", "退款售后");
        CATEGORY_LABELS.put("ORDER", "订单");
        CATEGORY_LABELS.put("ACCOUNT", "账号");
        CATEGORY_LABELS.put("PROMO", "优惠");
        CATEGORY_LABELS.put("OTHER", "其他");
    }

    private final HelpFaqMapper faqMapper;

    public HelpService(HelpFaqMapper faqMapper) {
        this.faqMapper = faqMapper;
    }

    /**
     * 帮助中心首页数据：分类（含条数）+ FAQ 列表。
     *
     * @param keyword  关键字，匹配问题与答案；空则不过滤
     * @param category 分类 key；空或 ALL 不过滤
     */
    public Map<String, Object> overview(String keyword, String category) {
        List<HelpFaq> all = faqMapper.selectList(Wrappers.<HelpFaq>lambdaQuery()
                .eq(HelpFaq::getDeleted, 0)
                .orderByDesc(HelpFaq::getHot)
                .orderByAsc(HelpFaq::getSort)
                .orderByAsc(HelpFaq::getId));

        // 分类条数以全量为准：搜索命中为空时，用户仍能看到各分类还有多少条
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (HelpFaq f : all) {
            counts.merge(f.getCategory(), 1, Integer::sum);
        }
        List<Map<String, Object>> categories = new ArrayList<>();
        categories.add(categoryItem("ALL", "全部", all.size()));
        for (Map.Entry<String, String> e : CATEGORY_LABELS.entrySet()) {
            categories.add(categoryItem(e.getKey(), e.getValue(), counts.getOrDefault(e.getKey(), 0)));
        }

        String cat = category == null ? "" : category.trim().toUpperCase(Locale.ROOT);
        String kw = keyword == null ? "" : keyword.trim();
        List<FaqVO> faqs = all.stream()
                .filter(f -> cat.isEmpty() || "ALL".equals(cat) || cat.equals(f.getCategory()))
                .filter(f -> kw.isEmpty()
                        || containsIgnoreCase(f.getQuestion(), kw)
                        || containsIgnoreCase(f.getAnswer(), kw))
                .map(this::toVO)
                .collect(Collectors.toList());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("categories", categories);
        result.put("faqs", faqs);
        result.put("keyword", kw);
        result.put("category", cat);
        return result;
    }

    private Map<String, Object> categoryItem(String key, String label, int count) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("key", key);
        item.put("label", label);
        item.put("count", count);
        return item;
    }

    private FaqVO toVO(HelpFaq f) {
        FaqVO vo = new FaqVO();
        vo.setId(f.getId());
        vo.setCategory(f.getCategory());
        vo.setCategoryLabel(CATEGORY_LABELS.getOrDefault(f.getCategory(), "其他"));
        vo.setQuestion(f.getQuestion());
        vo.setAnswer(f.getAnswer());
        vo.setHot(f.getHot() != null && f.getHot() == 1);
        return vo;
    }

    private boolean containsIgnoreCase(String text, String kw) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(kw.toLowerCase(Locale.ROOT));
    }
}
