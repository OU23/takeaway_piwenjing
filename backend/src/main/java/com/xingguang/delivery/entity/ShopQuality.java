package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 堂食品质档案主档（一行一店）。
 * 与 shop 一对一，主键复用 shop_id，仅新增表，不影响既有门店结构。
 */
@Data
@TableName("shop_quality")
public class ShopQuality {

    @TableId(value = "shop_id", type = IdType.INPUT)
    private Long shopId;

    /** 食安等级：A / B / C */
    private String grade;

    /** 最近一次检查机构 */
    private String inspectOrg;

    /** 最近一次检查日期 */
    private LocalDate inspectDate;

    /** 卫生评分 0-5 */
    private BigDecimal hygieneScore;

    /** 环境评分 0-5 */
    private BigDecimal envScore;

    /** 服务评分 0-5 */
    private BigDecimal serviceScore;

    /** 品质承诺文案 */
    private String promise;

    /** 是否通过品质堂食认证：1 是 0 否 */
    private Integer certified;

    private LocalDateTime updatedAt;
}
