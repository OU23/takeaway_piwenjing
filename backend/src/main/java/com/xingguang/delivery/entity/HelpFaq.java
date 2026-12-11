package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 帮助中心 FAQ（SRS 4.10）：内容型数据，运营可在后台维护。 */
@Data
@TableName("help_faq")
public class HelpFaq {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** DELIVERY 配送 / REFUND 退款 / ORDER 订单 / ACCOUNT 账号 / PROMO 优惠 / OTHER 其他 */
    private String category;

    private String question;
    private String answer;

    /** 1 热门，用于列表置顶与标签 */
    private Integer hot;

    /** 同分类内排序，小的在前 */
    private Integer sort;

    private Integer deleted;
    private LocalDateTime createdAt;
}
