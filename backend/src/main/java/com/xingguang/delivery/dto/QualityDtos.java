package com.xingguang.delivery.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** 透明厨房模块请求体。 */
public final class QualityDtos {

    private QualityDtos() {
    }

    @Data
    public static class ReviewReq {
        private Long dishId;
        private String dishName;

        @NotNull(message = "请打分")
        @Min(value = 1, message = "评分需 1-5")
        @Max(value = 5, message = "评分需 1-5")
        private Integer rating;

        private String content;
    }

    @Data
    public static class QualityUpdateReq {
        /** A / B / C */
        private String grade;
        private String inspectOrg;
        private LocalDate inspectDate;
        private BigDecimal hygieneScore;
        private BigDecimal envScore;
        private BigDecimal serviceScore;
        private String promise;
        private Integer certified;
    }

    @Data
    public static class LiveReq {
        private String streamUrl;
        private String coverImg;
        /** 0 未开播 / 1 直播中 / 2 暂停 */
        private Integer status;
    }

    @Data
    public static class TraceItemReq {
        @NotBlank(message = "食材名称不能为空")
        private String ingredient;
        private String origin;
        private String supplier;
        private Integer verified;
        private String batchNo;
        private String inspectResult;
        private LocalDate inspectDate;
        private String certNo;
    }

    @Data
    public static class TraceSaveReq {
        @NotNull(message = "溯源列表不能为空")
        private List<TraceItemReq> items;
    }

    @Data
    public static class TaskHandleReq {
        @NotBlank(message = "请填写处理结果")
        private String result;
        /** PROCESSING / DONE，默认 DONE */
        private String status;
    }
}
