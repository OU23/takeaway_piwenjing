package com.xingguang.delivery.vo;

import lombok.Data;

/** 单题判分结果，仅在提交后返回。 */
@Data
public class ExamResultItemVO {

    private Long questionId;
    private String stem;
    private String userAnswer;
    private String correctAnswer;
    private Boolean correct;
    private String explanation;
    private Integer score;
    private Integer gainedScore;
}
