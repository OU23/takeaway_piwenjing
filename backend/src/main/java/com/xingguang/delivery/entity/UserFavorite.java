package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户收藏（SRS 5.2.9）：店铺与商品共用一张表，target_type 区分。
 *
 * <p>同一 (user_id, target_type, target_id) 由库表唯一键约束，取消收藏直接物理删除，
 * 保证再次收藏不会被唯一键挡住。名称/图片为收藏时的快照，列表页无需回表关联。
 */
@Data
@TableName("user_favorite")
public class UserFavorite {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long userId;

    /** SHOP 店铺 / DISH 商品 */
    private String targetType;

    private Long targetId;

    /** 目标名称快照 */
    private String targetName;

    /** 目标图片 objectKey 快照，展示地址由后端动态拼接 */
    private String targetImg;

    /** 商品所属门店；店铺收藏时为门店自身 id */
    private Long shopId;

    private LocalDateTime createdAt;
}
