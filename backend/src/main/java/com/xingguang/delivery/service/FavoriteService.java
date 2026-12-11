package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.entity.Dish;
import com.xingguang.delivery.entity.Shop;
import com.xingguang.delivery.entity.UserFavorite;
import com.xingguang.delivery.mapper.DishMapper;
import com.xingguang.delivery.mapper.ShopMapper;
import com.xingguang.delivery.mapper.UserFavoriteMapper;
import com.xingguang.delivery.vo.FavoriteVO;
import com.xingguang.delivery.vo.FileVO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 用户收藏（SRS 5.2.9）。
 *
 * <p>收藏状态完全以服务端库表为准：前端不持有可持久化的本地状态，
 * 刷新后重新拉取即为真实值，避免「本地显示已收藏、服务端并没有」的漂移。
 * <p>切换接口幂等：已收藏再点取消、未收藏再点收藏都返回当前状态，
 * 并发重复插入由库表唯一键兜底。
 */
@Service
public class FavoriteService {

    /** 收藏目标类型 */
    public static final String TYPE_SHOP = "SHOP";
    public static final String TYPE_DISH = "DISH";

    private final UserFavoriteMapper favoriteMapper;
    private final ShopMapper shopMapper;
    private final DishMapper dishMapper;
    private final ObjectStorageService storage;

    public FavoriteService(UserFavoriteMapper favoriteMapper, ShopMapper shopMapper,
                           DishMapper dishMapper, ObjectStorageService storage) {
        this.favoriteMapper = favoriteMapper;
        this.shopMapper = shopMapper;
        this.dishMapper = dishMapper;
        this.storage = storage;
    }

    /** 我的收藏列表：按收藏时间倒序，图片已解析为可访问 URL。 */
    public List<FavoriteVO> listMine(long userId) {
        return favoriteMapper.selectList(Wrappers.<UserFavorite>lambdaQuery()
                        .eq(UserFavorite::getUserId, userId)
                        .orderByDesc(UserFavorite::getCreatedAt))
                .stream().map(this::toVO).collect(Collectors.toList());
    }

    /**
     * 切换收藏状态：存在则取消，不存在则新增。
     *
     * @return 切换后的状态（favorited=true 表示当前已收藏）
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean toggle(long userId, String targetType, long targetId) {
        String type = normalizeType(targetType);
        UserFavorite exist = favoriteMapper.selectOne(Wrappers.<UserFavorite>lambdaQuery()
                .eq(UserFavorite::getUserId, userId)
                .eq(UserFavorite::getTargetType, type)
                .eq(UserFavorite::getTargetId, targetId));
        if (exist != null) {
            favoriteMapper.deleteById(exist.getId());
            return false;
        }
        UserFavorite row = buildRow(userId, type, targetId);
        try {
            favoriteMapper.insert(row);
        } catch (DuplicateKeyException ignored) {
            // 并发下另一请求已插入：当前语义是「切换」，这里保持已收藏状态即可
            return true;
        }
        return true;
    }

    /** 查询单个目标是否已收藏，供店铺/商品页初始化按钮状态。 */
    public boolean isFavorited(long userId, String targetType, long targetId) {
        String type = normalizeType(targetType);
        return favoriteMapper.selectCount(Wrappers.<UserFavorite>lambdaQuery()
                .eq(UserFavorite::getUserId, userId)
                .eq(UserFavorite::getTargetType, type)
                .eq(UserFavorite::getTargetId, targetId)) > 0;
    }

    /** 校验类型白名单，避免任意字符串写进库 */
    private String normalizeType(String targetType) {
        String t = targetType == null ? "" : targetType.trim().toUpperCase();
        if (!TYPE_SHOP.equals(t) && !TYPE_DISH.equals(t)) {
            throw new BizException(10001, "收藏类型只能是 SHOP 或 DISH");
        }
        return t;
    }

    /** 校验目标存在并落名称/图片快照；目标删除后收藏项仍能显示名称。 */
    private UserFavorite buildRow(long userId, String type, long targetId) {
        UserFavorite row = new UserFavorite();
        row.setUserId(userId);
        row.setTargetType(type);
        row.setTargetId(targetId);
        if (TYPE_SHOP.equals(type)) {
            Shop shop = shopMapper.selectById(targetId);
            if (shop == null || isDeleted(shop.getDeleted())) {
                throw BizException.shop("店铺不存在或已下架");
            }
            row.setTargetName(shop.getName());
            row.setTargetImg(shop.getLogo() != null ? shop.getLogo() : shop.getHeaderImg());
            row.setShopId(shop.getId());
        } else {
            Dish dish = dishMapper.selectById(targetId);
            if (dish == null || isDeleted(dish.getDeleted())) {
                throw BizException.product("商品不存在或已下架");
            }
            row.setTargetName(dish.getName());
            row.setTargetImg(dish.getImage());
            row.setShopId(dish.getShopId());
        }
        return row;
    }

    private boolean isDeleted(Integer deleted) {
        return deleted != null && deleted > 0;
    }

    private FavoriteVO toVO(UserFavorite f) {
        FavoriteVO vo = new FavoriteVO();
        vo.setId(f.getId());
        vo.setTargetType(f.getTargetType());
        vo.setTargetId(f.getTargetId());
        vo.setTargetName(f.getTargetName());
        vo.setTargetImg(resolveMedia(f.getTargetImg()));
        vo.setShopId(f.getShopId());
        vo.setCreatedAt(f.getCreatedAt());
        return vo;
    }

    private String resolveMedia(String key) {
        if (key == null || key.isBlank() || !key.contains("/")) {
            return key;
        }
        FileVO vo = new FileVO();
        vo.setObjectKey(key);
        storage.applyUrl(vo);
        return vo.getUrl();
    }
}
