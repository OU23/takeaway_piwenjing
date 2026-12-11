package com.xingguang.delivery.controller;

import com.xingguang.delivery.common.Result;
import com.xingguang.delivery.service.FavoriteService;
import com.xingguang.delivery.support.CurrentUser;
import com.xingguang.delivery.vo.FavoriteVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 用户收藏（C 端）：列表 / 切换 / 状态查询。 */
@Tag(name = "10 收藏")
@RestController
@RequestMapping("/api/v1/favorites")
public class FavoriteController {

    private final FavoriteService favoriteService;
    private final CurrentUser currentUser;

    public FavoriteController(FavoriteService favoriteService, CurrentUser currentUser) {
        this.favoriteService = favoriteService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "我的收藏", description = "按收藏时间倒序，图片已解析为可访问 URL")
    @GetMapping
    public Result<List<FavoriteVO>> mine() {
        return Result.ok(favoriteService.listMine(currentUser.requireUserId()));
    }

    /**
     * 切换收藏：已收藏则取消、未收藏则新增，返回切换后的状态。
     * 用 POST + body 而不是 PUT/DELETE 两接口，是为了让前端一次请求拿到确定状态，
     * 避免「先查再改」之间状态漂移。
     */
    @Operation(summary = "切换收藏状态", description = "targetType=SHOP/DISH；返回 favorited 表示切换后是否已收藏")
    @PostMapping("/toggle")
    public Result<Map<String, Object>> toggle(@RequestBody Map<String, Object> body) {
        long uid = currentUser.requireUserId();
        String type = body.get("targetType") == null ? null : String.valueOf(body.get("targetType"));
        if (body.get("targetId") == null) {
            throw new com.xingguang.delivery.common.BizException(10001, "缺少 targetId");
        }
        long targetId;
        try {
            targetId = Long.parseLong(String.valueOf(body.get("targetId")));
        } catch (NumberFormatException e) {
            throw new com.xingguang.delivery.common.BizException(10001, "targetId 必须是数字");
        }
        boolean favorited = favoriteService.toggle(uid, type, targetId);
        return Result.ok(Map.of("targetType", type.toUpperCase(), "targetId", targetId, "favorited", favorited));
    }

    @Operation(summary = "查询是否已收藏", description = "供店铺/商品页初始化收藏按钮状态")
    @GetMapping("/status")
    public Result<Map<String, Object>> status(@RequestParam String targetType, @RequestParam long targetId) {
        boolean favorited = favoriteService.isFavorited(currentUser.requireUserId(), targetType, targetId);
        return Result.ok(Map.of("targetType", targetType.toUpperCase(), "targetId", targetId, "favorited", favorited));
    }
}
