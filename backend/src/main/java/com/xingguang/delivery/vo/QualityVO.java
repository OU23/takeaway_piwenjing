package com.xingguang.delivery.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 堂食品质档案（门店详情页展示）。 */
@Data
public class QualityVO {

    private Long shopId;

    /** 是否通过品质堂食认证 */
    private boolean certified;

    /** 食安等级 A/B/C */
    private String grade;
    /** 等级中文说明，如「A级 · 优秀」 */
    private String gradeLabel;

    private String inspectOrg;
    private LocalDate inspectDate;

    /** 卫生 / 环境 / 服务，0-5 */
    private BigDecimal hygieneScore;
    private BigDecimal envScore;
    private BigDecimal serviceScore;

    /** 品质承诺 */
    private String promise;

    private LocalDateTime updatedAt;

    /** 食材溯源 */
    private List<TraceItem> traces = new ArrayList<>();

    /** 顾客反馈与改进跟踪（按时间倒序） */
    private List<LogItem> logs = new ArrayList<>();

    // ---------- 透明厨房 ----------

    /** 后厨直播 */
    private LiveInfo live;

    /** 顾客品质评价（最近 20 条） */
    private List<ReviewItem> reviews = new ArrayList<>();

    /** 评分汇总 */
    private RatingSummary ratingSummary;

    /** 待处理改进任务数 */
    private long openTaskCount;
    /** 已完成改进任务数 */
    private long doneTaskCount;

    @Data
    public static class TraceItem {
        private Long id;
        private String ingredient;
        private String origin;
        private String supplier;
        private boolean verified;
        /** 批次号（溯源码） */
        private String batchNo;
        private String inspectResult;
        private LocalDate inspectDate;
        private String certNo;
    }

    @Data
    public static class LiveInfo {
        private Integer status;
        private String statusLabel;
        private String streamUrl;
        private String coverImg;
        private LocalDateTime startedAt;
    }

    @Data
    public static class ReviewItem {
        private Long userId;
        private String nickname;
        private String dishName;
        private Integer rating;
        private String content;
        private LocalDateTime createdAt;
    }

    @Data
    public static class RatingSummary {
        private double avg;
        private int count;
        /** 星级 -> 人数，key 为 1..5 */
        private java.util.Map<Integer, Integer> distribution = new java.util.LinkedHashMap<>();
    }

    @Data
    public static class LogItem {
        private String feedback;
        private String action;
        private String status;
        private String statusLabel;
        private LocalDateTime createdAt;
    }
}
