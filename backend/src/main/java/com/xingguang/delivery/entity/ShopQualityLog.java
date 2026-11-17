package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 顾客品质反馈与改进跟踪记录。 */
@Data
@TableName("shop_quality_log")
public class ShopQualityLog {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long shopId;

    /** 顾客反馈摘要 */
    private String feedback;

    /** 改进措施 */
    private String action;

    /** DONE 已改善 / DOING 跟进中 */
    private String status;

    private LocalDateTime createdAt;
}
