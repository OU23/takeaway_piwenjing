package com.xingguang.delivery.controller;

import com.xingguang.delivery.common.Result;
import com.xingguang.delivery.dto.QualityDtos;
import com.xingguang.delivery.service.QualityService;
import com.xingguang.delivery.support.CurrentUser;
import com.xingguang.delivery.vo.QualityVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 顾客侧：堂食「透明厨房·品质看得见」专区。 */
@Tag(name = "10 透明厨房")
@RestController
@RequestMapping("/api/v1/shops/{shopId}/quality")
public class QualityController {

    private final QualityService qualityService;
    private final CurrentUser currentUser;

    public QualityController(QualityService qualityService, CurrentUser currentUser) {
        this.qualityService = qualityService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "品质透明专区聚合",
            description = "卫生评级、三项评分、后厨直播、食材溯源、顾客评价与评分汇总")
    @GetMapping
    public Result<QualityVO> detail(@PathVariable Long shopId) {
        return Result.ok(qualityService.detail(shopId));
    }

    @Operation(summary = "溯源码查询", description = "支持检测报告编号 / 批次号 / 记录主键")
    @GetMapping("/trace")
    public Result<QualityVO.TraceItem> trace(@PathVariable Long shopId,
                                             @RequestParam String code) {
        return Result.ok(qualityService.traceByCode(shopId, code));
    }

    @Operation(summary = "品质评价列表")
    @GetMapping("/reviews")
    public Result<List<QualityVO.ReviewItem>> reviews(@PathVariable Long shopId,
                                                      @RequestParam(defaultValue = "1") int page,
                                                      @RequestParam(defaultValue = "20") int size) {
        return Result.ok(qualityService.reviews(shopId, page, size));
    }

    @Operation(summary = "提交品质评价", description = "1-5 星 + 留言；评分 ≤3 自动生成商家改进任务单")
    @PostMapping("/reviews")
    public Result<QualityVO.ReviewItem> addReview(@PathVariable Long shopId,
                                                  @Valid @RequestBody QualityDtos.ReviewReq req) {
        // 与项目其它 C 端写接口一致：演示环境允许回落演示用户；生产可改为 requireUserId()
        long userId = currentUser.userId();
        return Result.ok(qualityService.addReview(userId, shopId, req));
    }
}
