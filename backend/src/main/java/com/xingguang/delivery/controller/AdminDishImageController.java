package com.xingguang.delivery.controller;

import com.xingguang.delivery.common.Result;
import com.xingguang.delivery.entity.DishImageJob;
import com.xingguang.delivery.entity.DishImageSourceRecord;
import com.xingguang.delivery.service.DishImageFillService;
import com.xingguang.delivery.support.CurrentAdmin;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 运营后台：商品图片自动补全（演示工具，默认关闭）。
 *
 * <p>所有接口需管理角色且写操作需 requireManage；图源开关与版权免责见
 * {@code docs/商品图片自动补全方案.md}。
 */
@Tag(name = "11 商品图片补全")
@RestController
@RequestMapping("/api/v1/admin/dish-images")
public class AdminDishImageController {

    private final DishImageFillService fillService;
    private final CurrentAdmin currentAdmin;

    public AdminDishImageController(DishImageFillService fillService, CurrentAdmin currentAdmin) {
        this.fillService = fillService;
        this.currentAdmin = currentAdmin;
    }

    @Operation(summary = "启动批量补图任务", description = "dryRun=true 只预览匹配不写库")
    @PostMapping("/fill")
    public Result<Map<String, Object>> fill(@RequestParam(defaultValue = "false") boolean dryRun,
                                            @RequestParam(defaultValue = "false") boolean force) {
        currentAdmin.requireManage();
        long jobId = fillService.start(dryRun, force);
        return Result.ok(Map.of("jobId", jobId, "dryRun", dryRun));
    }

    @Operation(summary = "查询任务进度")
    @GetMapping("/fill/{jobId}")
    public Result<DishImageJob> progress(@PathVariable long jobId) {
        return Result.ok(fillService.progress(jobId));
    }

    @Operation(summary = "最近一次任务")
    @GetMapping("/fill/latest")
    public Result<DishImageJob> latest() {
        return Result.ok(fillService.latest());
    }

    @Operation(summary = "取消任务")
    @PostMapping("/fill/{jobId}/cancel")
    public Result<Void> cancel(@PathVariable long jobId) {
        currentAdmin.requireManage();
        fillService.cancel(jobId);
        return Result.ok();
    }

    @Operation(summary = "商品图片来源留痕", description = "来源/作者/许可/抓取时间，用于版权追溯")
    @GetMapping("/source/{dishId}")
    public Result<List<DishImageSourceRecord>> sourceOf(@PathVariable long dishId) {
        return Result.ok(fillService.sourceOf(dishId));
    }
}
