package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 顾客对菜品/门店的品质评价（透明厨房专区的评分留言）。 */
@Data
@TableName("quality_review")
public class QualityReview {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long shopId;
    private Long userId;
    private Long dishId;
    private String dishName;

    /** 1-5 */
    private Integer rating;
    private String content;
    private LocalDateTime createdAt;

    @TableField(exist = false)
    private String nickname;
    @TableField(exist = false)
    private String avatar;
}
