package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

/** 食材溯源明细（一店多条），含批次与检测信息。 */
@Data
@TableName("shop_trace")
public class ShopTrace {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long shopId;

    /** 食材名称 */
    private String ingredient;

    /** 产地 */
    private String origin;

    /** 供应商 */
    private String supplier;

    /** 是否可核验：1 是 0 否 */
    private Integer verified;

    /** 批次号（溯源码查询用） */
    private String batchNo;

    /** 检测结果：合格 / 待检 / 不合格 */
    private String inspectResult;

    /** 检测日期 */
    private LocalDate inspectDate;

    /** 检测报告编号 */
    private String certNo;

    private Integer sort;
}
