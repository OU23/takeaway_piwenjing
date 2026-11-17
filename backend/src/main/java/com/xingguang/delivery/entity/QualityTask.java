package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 品质改进任务单：系统汇总差评/低分自动生成，推送给商家处理，
 * 商家处理完成后回传结果，形成「评价 → 任务 → 改进 → 回传」闭环。
 */
@Data
@TableName("quality_task")
public class QualityTask {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long shopId;

    /** REVIEW / RATING / MANUAL */
    private String sourceType;
    private Long sourceId;

    private String title;
    private String detail;

    /** 1 低 / 2 中 / 3 高 */
    private Integer priority;

    /** PENDING / PROCESSING / DONE */
    private String status;

    /** 商家回传的处理结果 */
    private String result;

    private LocalDateTime createdAt;
    private LocalDateTime handledAt;
}
