package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 外卖考试题库：当前仅支持单选题，答案不对前端公开。 */
@Data
@TableName("exam_question")
public class ExamQuestion {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** SINGLE 单选 */
    private String type;

    private String stem;

    /** 选项 JSON 数组：{key,text} */
    private String optionsJson;

    /** 正确答案 key */
    private String answer;

    private String explanation;

    private Integer score;

    private Integer sortNo;

    private Integer enabled;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
