package com.xingguang.delivery.vo;

import lombok.Data;

import java.util.List;
import java.util.Map;

/** 考试题目展示对象：不返回答案与解析。 */
@Data
public class ExamQuestionVO {

    private Long id;
    private String type;
    private String stem;
    private List<Map<String, String>> options;
    private Integer score;
}
