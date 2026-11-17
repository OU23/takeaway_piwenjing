package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.dto.QualityDtos;
import com.xingguang.delivery.entity.KitchenLive;
import com.xingguang.delivery.entity.QualityReview;
import com.xingguang.delivery.entity.QualityTask;
import com.xingguang.delivery.entity.Shop;
import com.xingguang.delivery.entity.ShopQuality;
import com.xingguang.delivery.entity.ShopTrace;
import com.xingguang.delivery.entity.AppUser;
import com.xingguang.delivery.mapper.*;
import com.xingguang.delivery.vo.QualityVO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 透明厨房·品质看得见：
 * 顾客侧读取直播/评级/溯源/评价与评分汇总；商家侧维护档案、直播、溯源与改进任务单；
 * 顾客给出低分时自动生成改进任务单，形成「评价 → 任务 → 改进 → 回传」闭环。
 */
@Service
public class QualityService {

    private final ShopMapper shopMapper;
    private final ShopQualityMapper shopQualityMapper;
    private final ShopTraceMapper shopTraceMapper;
    private final KitchenLiveMapper kitchenLiveMapper;
    private final QualityReviewMapper qualityReviewMapper;
    private final QualityTaskMapper qualityTaskMapper;
    private final AppUserMapper userMapper;
    private final ShopQueryService shopQueryService;

    public QualityService(ShopMapper shopMapper, ShopQualityMapper shopQualityMapper,
                          ShopTraceMapper shopTraceMapper, KitchenLiveMapper kitchenLiveMapper,
                          QualityReviewMapper qualityReviewMapper, QualityTaskMapper qualityTaskMapper,
                          AppUserMapper userMapper, ShopQueryService shopQueryService) {
        this.shopMapper = shopMapper;
        this.shopQualityMapper = shopQualityMapper;
        this.shopTraceMapper = shopTraceMapper;
        this.kitchenLiveMapper = kitchenLiveMapper;
        this.qualityReviewMapper = qualityReviewMapper;
        this.qualityTaskMapper = qualityTaskMapper;
        this.userMapper = userMapper;
        this.shopQueryService = shopQueryService;
    }

    // ==================== 顾客侧 ====================

    /** 品质透明专区聚合数据：评级 + 直播 + 溯源 + 评价 + 评分汇总 + 任务统计。 */
    public QualityVO detail(Long shopId) {
        QualityVO vo = shopQueryService.quality(shopId);
        vo.setLive(live(shopId));
        List<QualityReview> reviews = qualityReviewMapper.selectList(Wrappers.<QualityReview>lambdaQuery()
                .eq(QualityReview::getShopId, shopId)
                .orderByDesc(QualityReview::getCreatedAt)
                .last("limit 20"));
        fillNickname(reviews);
        vo.setReviews(reviews.stream().map(this::toReviewItem).collect(Collectors.toList()));
        vo.setRatingSummary(summary(shopId));

        Long open = qualityTaskMapper.selectCount(Wrappers.<QualityTask>lambdaQuery()
                .eq(QualityTask::getShopId, shopId).ne(QualityTask::getStatus, "DONE"));
        Long done = qualityTaskMapper.selectCount(Wrappers.<QualityTask>lambdaQuery()
                .eq(QualityTask::getShopId, shopId).eq(QualityTask::getStatus, "DONE"));
        vo.setOpenTaskCount(open == null ? 0 : open);
        vo.setDoneTaskCount(done == null ? 0 : done);
        return vo;
    }

    /** 溯源码查询：支持检测报告编号 / 批次号 / 主键。 */
    public QualityVO.TraceItem traceByCode(Long shopId, String code) {
        if (code == null || code.isBlank()) {
            throw new BizException(400, "请输入溯源码");
        }
        String key = code.trim();
        List<ShopTrace> list = shopTraceMapper.selectList(Wrappers.<ShopTrace>lambdaQuery()
                .eq(ShopTrace::getShopId, shopId)
                .and(w -> w.eq(ShopTrace::getCertNo, key).or().eq(ShopTrace::getBatchNo, key)));
        if (list.isEmpty()) {
            try {
                ShopTrace t = shopTraceMapper.selectById(Long.parseLong(key));
                if (t != null && Objects.equals(t.getShopId(), shopId)) {
                    list = List.of(t);
                }
            } catch (NumberFormatException ignored) {
                // 非数字编码，保持空结果
            }
        }
        if (list.isEmpty()) {
            throw new BizException(404, "未查询到该溯源码对应的食材记录");
        }
        ShopTrace t = list.get(0);
        QualityVO.TraceItem item = new QualityVO.TraceItem();
        item.setId(t.getId());
        item.setIngredient(t.getIngredient());
        item.setOrigin(t.getOrigin());
        item.setSupplier(t.getSupplier());
        item.setVerified(t.getVerified() != null && t.getVerified() == 1);
        item.setBatchNo(t.getBatchNo());
        item.setInspectResult(t.getInspectResult());
        item.setInspectDate(t.getInspectDate());
        item.setCertNo(t.getCertNo());
        return item;
    }

    public List<QualityVO.ReviewItem> reviews(Long shopId, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.max(1, Math.min(size, 50));
        List<QualityReview> list = qualityReviewMapper.selectList(Wrappers.<QualityReview>lambdaQuery()
                .eq(QualityReview::getShopId, shopId)
                .orderByDesc(QualityReview::getCreatedAt)
                .last("limit " + s + " offset " + (p - 1) * s));
        fillNickname(list);
        return list.stream().map(this::toReviewItem).collect(Collectors.toList());
    }

    /** 顾客打分留言；评分 ≤ 3 时自动生成改进任务单。 */
    @Transactional(rollbackFor = Exception.class)
    public QualityVO.ReviewItem addReview(Long userId, Long shopId, QualityDtos.ReviewReq req) {
        ensureShop(shopId);
        QualityReview r = new QualityReview();
        r.setShopId(shopId);
        r.setUserId(userId);
        r.setDishId(req.getDishId());
        r.setDishName(req.getDishName());
        r.setRating(req.getRating());
        r.setContent(req.getContent());
        r.setCreatedAt(LocalDateTime.now());
        qualityReviewMapper.insert(r);

        if (req.getRating() != null && req.getRating() <= 3) {
            QualityTask task = new QualityTask();
            task.setShopId(shopId);
            task.setSourceType("REVIEW");
            task.setSourceId(r.getId());
            String target = req.getDishName() == null || req.getDishName().isBlank()
                    ? "门店整体体验" : "「" + req.getDishName() + "」";
            task.setTitle(target + "收到 " + req.getRating() + " 星评价");
            task.setDetail(req.getContent() == null || req.getContent().isBlank()
                    ? "顾客未填写文字，请主动联系了解具体情况。" : req.getContent());
            task.setPriority(req.getRating() <= 2 ? 3 : 2);
            task.setStatus("PENDING");
            task.setCreatedAt(LocalDateTime.now());
            qualityTaskMapper.insert(task);
        }
        fillNickname(List.of(r));
        return toReviewItem(r);
    }

    // ==================== 商家侧 ====================

    /** 商家品质工作台：档案 + 直播 + 任务单。 */
    public Map<String, Object> merchantOverview(Long shopId) {
        ensureShop(shopId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("quality", detail(shopId));
        data.put("tasks", qualityTaskMapper.selectList(Wrappers.<QualityTask>lambdaQuery()
                .eq(QualityTask::getShopId, shopId)
                .orderByAsc(QualityTask::getStatus)
                .orderByDesc(QualityTask::getCreatedAt)));
        return data;
    }

    /** 录入/更新卫生评级与承诺。 */
    @Transactional(rollbackFor = Exception.class)
    public ShopQuality updateQuality(Long shopId, QualityDtos.QualityUpdateReq req) {
        ensureShop(shopId);
        ShopQuality q = shopQualityMapper.selectById(shopId);
        boolean create = q == null;
        if (create) {
            q = new ShopQuality();
            q.setShopId(shopId);
            q.setCertified(1);
        }
        if (req.getGrade() != null) {
            q.setGrade(req.getGrade().toUpperCase());
        }
        if (req.getInspectOrg() != null) {
            q.setInspectOrg(req.getInspectOrg());
        }
        if (req.getInspectDate() != null) {
            q.setInspectDate(req.getInspectDate());
        }
        if (req.getHygieneScore() != null) {
            q.setHygieneScore(req.getHygieneScore());
        }
        if (req.getEnvScore() != null) {
            q.setEnvScore(req.getEnvScore());
        }
        if (req.getServiceScore() != null) {
            q.setServiceScore(req.getServiceScore());
        }
        if (req.getPromise() != null) {
            q.setPromise(req.getPromise());
        }
        if (req.getCertified() != null) {
            q.setCertified(req.getCertified());
        }
        if (create) {
            shopQualityMapper.insert(q);
        } else {
            shopQualityMapper.updateById(q);
        }
        return q;
    }

    /** 开通 / 暂停 / 关闭后厨直播。 */
    @Transactional(rollbackFor = Exception.class)
    public KitchenLive updateLive(Long shopId, QualityDtos.LiveReq req) {
        ensureShop(shopId);
        KitchenLive live = kitchenLiveMapper.selectById(shopId);
        boolean create = live == null;
        if (create) {
            live = new KitchenLive();
            live.setShopId(shopId);
        }
        if (req.getStreamUrl() != null) {
            live.setStreamUrl(req.getStreamUrl());
        }
        if (req.getCoverImg() != null) {
            live.setCoverImg(req.getCoverImg());
        }
        if (req.getStatus() != null) {
            live.setStatus(req.getStatus());
            if (req.getStatus() == 1) {
                live.setStartedAt(live.getStartedAt() == null ? LocalDateTime.now() : live.getStartedAt());
            } else {
                live.setStartedAt(null);
            }
        }
        live.setUpdatedAt(LocalDateTime.now());
        if (create) {
            kitchenLiveMapper.insert(live);
        } else {
            kitchenLiveMapper.updateById(live);
        }
        return live;
    }

    /** 覆盖式保存食材溯源（含批次与检测信息）。 */
    @Transactional(rollbackFor = Exception.class)
    public List<ShopTrace> saveTraces(Long shopId, List<QualityDtos.TraceItemReq> items) {
        ensureShop(shopId);
        shopTraceMapper.delete(Wrappers.<ShopTrace>lambdaQuery().eq(ShopTrace::getShopId, shopId));
        List<ShopTrace> saved = new ArrayList<>();
        int sort = 0;
        for (QualityDtos.TraceItemReq it : items) {
            ShopTrace t = new ShopTrace();
            t.setShopId(shopId);
            t.setIngredient(it.getIngredient());
            t.setOrigin(it.getOrigin());
            t.setSupplier(it.getSupplier());
            t.setVerified(it.getVerified() == null ? 1 : it.getVerified());
            t.setBatchNo(it.getBatchNo());
            t.setInspectResult(it.getInspectResult());
            t.setInspectDate(it.getInspectDate());
            t.setCertNo(it.getCertNo());
            t.setSort(++sort);
            shopTraceMapper.insert(t);
            saved.add(t);
        }
        return saved;
    }

    /** 商家处理任务单并回传结果。 */
    @Transactional(rollbackFor = Exception.class)
    public QualityTask handleTask(Long shopId, Long taskId, QualityDtos.TaskHandleReq req) {
        QualityTask task = qualityTaskMapper.selectById(taskId);
        if (task == null) {
            throw new BizException(404, "任务单不存在");
        }
        if (!Objects.equals(task.getShopId(), shopId)) {
            throw new BizException(403, "无权处理其他门店的任务单");
        }
        task.setResult(req.getResult());
        task.setStatus(req.getStatus() == null || req.getStatus().isBlank() ? "DONE" : req.getStatus());
        task.setHandledAt(LocalDateTime.now());
        qualityTaskMapper.updateById(task);
        return task;
    }

    // ==================== 内部 ====================

    private void ensureShop(Long shopId) {
        Shop shop = shopMapper.selectById(shopId);
        if (shop == null || (shop.getDeleted() != null && shop.getDeleted() == 1)) {
            throw new BizException(404, "门店不存在");
        }
    }

    private QualityVO.LiveInfo live(Long shopId) {
        KitchenLive l = kitchenLiveMapper.selectById(shopId);
        QualityVO.LiveInfo info = new QualityVO.LiveInfo();
        if (l == null) {
            info.setStatus(0);
            info.setStatusLabel("未开播");
            return info;
        }
        info.setStatus(l.getStatus());
        info.setStatusLabel(switch (l.getStatus() == null ? 0 : l.getStatus()) {
            case 1 -> "直播中";
            case 2 -> "已暂停";
            default -> "未开播";
        });
        info.setStreamUrl(l.getStreamUrl());
        info.setCoverImg(l.getCoverImg());
        info.setStartedAt(l.getStartedAt());
        return info;
    }

    private QualityVO.RatingSummary summary(Long shopId) {
        List<QualityReview> all = qualityReviewMapper.selectList(Wrappers.<QualityReview>lambdaQuery()
                .eq(QualityReview::getShopId, shopId)
                .isNotNull(QualityReview::getRating));
        QualityVO.RatingSummary s = new QualityVO.RatingSummary();
        Map<Integer, Integer> dist = new LinkedHashMap<>();
        for (int i = 5; i >= 1; i--) {
            dist.put(i, 0);
        }
        if (all.isEmpty()) {
            s.setAvg(0);
            s.setCount(0);
            s.setDistribution(dist);
            return s;
        }
        int sum = 0;
        for (QualityReview r : all) {
            int score = r.getRating();
            sum += score;
            dist.put(score, dist.getOrDefault(score, 0) + 1);
        }
        s.setCount(all.size());
        s.setAvg(Math.round(sum * 10.0 / all.size()) / 10.0);
        s.setDistribution(dist);
        return s;
    }

    private void fillNickname(List<QualityReview> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Set<Long> ids = list.stream().map(QualityReview::getUserId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return;
        }
        Map<Long, AppUser> users = userMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(AppUser::getId, u -> u, (a, b) -> a));
        for (QualityReview r : list) {
            AppUser u = users.get(r.getUserId());
            r.setNickname(u == null ? "匿名顾客" : u.getNickname());
            r.setAvatar(u == null ? null : u.getAvatar());
        }
    }

    private QualityVO.ReviewItem toReviewItem(QualityReview r) {
        QualityVO.ReviewItem item = new QualityVO.ReviewItem();
        item.setUserId(r.getUserId());
        item.setNickname(r.getNickname());
        item.setDishName(r.getDishName());
        item.setRating(r.getRating());
        item.setContent(r.getContent());
        item.setCreatedAt(r.getCreatedAt());
        return item;
    }
}
