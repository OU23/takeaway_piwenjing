package com.xingguang.delivery.vo;

import lombok.Data;

import java.time.LocalDateTime;

/** 成绩列表摘要。 */
@Data
public class ExamRecordVO {

    private Long id;
    private Integer score;
    private Integer fullScore;
    private Integer correctCount;
    private Integer totalCount;
    private Integer unansweredCount;
    private LocalDateTime submittedAt;
}
