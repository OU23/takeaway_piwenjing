package com.xingguang.delivery.controller;

import com.xingguang.delivery.common.Result;
import com.xingguang.delivery.service.HelpService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 帮助中心（SRS 4.10）：公开接口，未登录也能看常见问题。
 * 客服入口本身需要登录（会话要绑定用户），但帮助内容没有隐私，不应拦在登录后面。
 */
@Tag(name = "12 帮助中心")
@RestController
@RequestMapping("/api/v1/help")
public class HelpController {

    private final HelpService helpService;

    public HelpController(HelpService helpService) {
        this.helpService = helpService;
    }

    @Operation(summary = "帮助中心 FAQ", description = "返回分类（含条数）与问题列表；支持关键字与分类筛选")
    @GetMapping("/faqs")
    public Result<Map<String, Object>> faqs(@RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) String category) {
        return Result.ok(helpService.overview(keyword, category));
    }
}
