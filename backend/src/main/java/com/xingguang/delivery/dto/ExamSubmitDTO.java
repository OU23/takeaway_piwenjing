package com.xingguang.delivery.dto;

import lombok.Data;

import java.util.List;

/** 外卖考试提交入参。未提交的题目按未作答计 0 分。 */
@Data
public class ExamSubmitDTO {

    private List<Answer> answers;

    @Data
    public static class Answer {
        private Long questionId;
        private String optionKey;
    }
}
