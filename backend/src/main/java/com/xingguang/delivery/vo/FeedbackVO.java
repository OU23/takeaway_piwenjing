package com.xingguang.delivery.vo;

import lombok.Data;

import java.time.LocalDateTime;

/** 用户反馈（写入 complaint 表）的展示对象。 */
@Data
public class FeedbackVO {

    private Long id;

    /** 关联订单号，可为空 */
    private String orderNo;

    /** REFUND/DELAY/QUALITY/SERVICE/OTHER */
    private String type;

    private String typeLabel;

    /** NORMAL/URGENT */
    private String level;

    private String levelLabel;

    private String content;

    /** OPEN/HANDLING/RESOLVED/CLOSED */
    private String status;

    private String statusLabel;

    /** 客服处理备注，未处理时为空 */
    private String handleNote;

    private LocalDateTime createdAt;
}
