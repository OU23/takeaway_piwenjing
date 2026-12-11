package com.xingguang.delivery.controller;

import com.xingguang.delivery.common.Result;
import com.xingguang.delivery.service.FeedbackService;
import com.xingguang.delivery.support.CurrentUser;
import com.xingguang.delivery.vo.FeedbackVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 意见反馈（SRS 4.10）：写入 complaint 表，运营后台客诉管理可见。 */
@Tag(name = "13 意见反馈")
@RestController
@RequestMapping("/api/v1/feedback")
public class FeedbackController {

    private final FeedbackService feedbackService;
    private final CurrentUser currentUser;

    public FeedbackController(FeedbackService feedbackService, CurrentUser currentUser) {
        this.feedbackService = feedbackService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "提交反馈", description = "type=REFUND/DELAY/QUALITY/SERVICE/OTHER；orderNo 可选但必须属于当前用户")
    @PostMapping
    public Result<FeedbackVO> submit(@RequestBody Map<String, Object> body) {
        return Result.ok(feedbackService.submit(currentUser.requireUserId(), body));
    }

    @Operation(summary = "我的反馈", description = "按提交时间倒序，最多 20 条，含处理状态与客服备注")
    @GetMapping("/mine")
    public Result<List<FeedbackVO>> mine() {
        return Result.ok(feedbackService.listMine(currentUser.requireUserId()));
    }
}
