package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 外卖考试成绩：一个用户只允许提交一次，唯一键 uk_exam_user。 */
@Data
@TableName("exam_record")
public class ExamRecord {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long userId;

    /** 提交答案快照 JSON：{questionId: optionKey} */
    private String answersJson;

    private Integer score;

    private Integer correctCount;

    private Integer totalCount;

    private Integer unansweredCount;

    private LocalDateTime submittedAt;

    private LocalDateTime createdAt;
}
