package com.xingguang.delivery.controller;

import com.xingguang.delivery.common.Result;
import com.xingguang.delivery.dto.ExamSubmitDTO;
import com.xingguang.delivery.service.ExamService;
import com.xingguang.delivery.support.CurrentUser;
import com.xingguang.delivery.vo.ExamQuestionVO;
import com.xingguang.delivery.vo.ExamRecordVO;
import com.xingguang.delivery.vo.ExamResultVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 外卖考试：题目、提交、成绩。 */
@Tag(name = "16 外卖考试")
@RestController
@RequestMapping("/api/v1/exam")
public class ExamController {

    private final ExamService examService;
    private final CurrentUser currentUser;

    public ExamController(ExamService examService, CurrentUser currentUser) {
        this.examService = examService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "考试题目", description = "只返回题干与选项，不返回答案和解析")
    @GetMapping("/questions")
    public Result<List<ExamQuestionVO>> questions() {
        return Result.ok(examService.questions());
    }

    @Operation(summary = "提交考试", description = "自动评分并记录成绩；未答题目计 0 分，重复提交返回错误")
    @PostMapping("/submit")
    public Result<ExamResultVO> submit(@RequestBody ExamSubmitDTO body) {
        return Result.ok(examService.submit(currentUser.requireUserId(), body));
    }

    @Operation(summary = "最近成绩", description = "未参加考试时 data 为 null")
    @GetMapping("/result")
    public Result<ExamResultVO> result() {
        return Result.ok(examService.result(currentUser.requireUserId()));
    }

    @Operation(summary = "成绩列表", description = "按提交时间倒序，仅当前用户")
    @GetMapping("/records")
    public Result<List<ExamRecordVO>> records() {
        return Result.ok(examService.records(currentUser.requireUserId()));
    }
}
