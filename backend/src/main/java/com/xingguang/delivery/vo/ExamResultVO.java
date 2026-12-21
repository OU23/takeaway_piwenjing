package com.xingguang.delivery.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/** 考试成绩详情。 */
@Data
public class ExamResultVO {

    private Long recordId;
    private Integer score;
    private Integer fullScore;
    private Integer correctCount;
    private Integer totalCount;
    private Integer unansweredCount;
    private LocalDateTime submittedAt;
    private List<ExamResultItemVO> items;
}
