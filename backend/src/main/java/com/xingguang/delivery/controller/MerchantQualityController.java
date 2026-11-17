package com.xingguang.delivery.controller;

import com.xingguang.delivery.common.Result;
import com.xingguang.delivery.dto.QualityDtos;
import com.xingguang.delivery.entity.KitchenLive;
import com.xingguang.delivery.entity.QualityTask;
import com.xingguang.delivery.entity.ShopQuality;
import com.xingguang.delivery.entity.ShopTrace;
import com.xingguang.delivery.service.QualityService;
import com.xingguang.delivery.support.CurrentMerchant;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 商家侧：透明厨房品质工作台（档案 / 直播 / 溯源 / 改进任务单）。 */
@Tag(name = "11 商家品质工作台")
@RestController
@RequestMapping("/api/v1/merchant/quality")
public class MerchantQualityController {

    private final QualityService qualityService;
    private final CurrentMerchant currentMerchant;

    public MerchantQualityController(QualityService qualityService, CurrentMerchant currentMerchant) {
        this.qualityService = qualityService;
        this.currentMerchant = currentMerchant;
    }

    @Operation(summary = "品质工作台", description = "档案 + 直播状态 + 改进任务单")
    @GetMapping
    public Result<Map<String, Object>> overview() {
        return Result.ok(qualityService.merchantOverview(currentMerchant.shopId()));
    }

    @Operation(summary = "录入/更新卫生评级与承诺")
    @PutMapping
    public Result<ShopQuality> updateQuality(@Valid @RequestBody QualityDtos.QualityUpdateReq req) {
        return Result.ok(qualityService.updateQuality(currentMerchant.shopId(), req));
    }

    @Operation(summary = "开通/暂停后厨直播", description = "status: 0 未开播 / 1 直播中 / 2 暂停")
    @PutMapping("/live")
    public Result<KitchenLive> updateLive(@RequestBody QualityDtos.LiveReq req) {
        return Result.ok(qualityService.updateLive(currentMerchant.shopId(), req));
    }

    @Operation(summary = "保存食材溯源与检测信息", description = "覆盖式保存整张表")
    @PutMapping("/traces")
    public Result<List<ShopTrace>> saveTraces(@Valid @RequestBody QualityDtos.TraceSaveReq req) {
        return Result.ok(qualityService.saveTraces(currentMerchant.shopId(), req.getItems()));
    }

    @Operation(summary = "改进任务单列表")
    @GetMapping("/tasks")
    @SuppressWarnings("unchecked")
    public Result<List<QualityTask>> tasks() {
        Map<String, Object> data = qualityService.merchantOverview(currentMerchant.shopId());
        return Result.ok((List<QualityTask>) data.get("tasks"));
    }

    @Operation(summary = "处理任务单并回传结果")
    @PostMapping("/tasks/{id}/handle")
    public Result<QualityTask> handle(@PathVariable Long id,
                                      @Valid @RequestBody QualityDtos.TaskHandleReq req) {
        return Result.ok(qualityService.handleTask(currentMerchant.shopId(), id, req));
    }
}
