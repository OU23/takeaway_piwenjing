package com.xingguang.delivery.controller;

import com.xingguang.delivery.common.PageResult;
import com.xingguang.delivery.common.Result;
import com.xingguang.delivery.service.InviteService;
import com.xingguang.delivery.service.MilestoneService;
import com.xingguang.delivery.service.RegisterIpLimiter;
import com.xingguang.delivery.support.CurrentUser;
import com.xingguang.delivery.vo.InviteMilestoneVO;
import com.xingguang.delivery.vo.InviteRankingVO;
import com.xingguang.delivery.vo.InviteRelationVO;
import com.xingguang.delivery.vo.InviteRewardVO;
import com.xingguang.delivery.vo.InviteSummaryVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 邀请有礼（SRS 4.6）：用户端。
 *
 * <p>除 /validate 外均需登录：邀请码与奖励都绑定到具体账号。
 * /validate 是公开接口，供注册页在提交前实时校验邀请码是否有效。
 */
@Tag(name = "15 邀请有礼")
@RestController
@RequestMapping("/api/v1/invite")
public class InviteController {

    private final InviteService inviteService;
    private final MilestoneService milestoneService;
    private final CurrentUser currentUser;

    public InviteController(InviteService inviteService, MilestoneService milestoneService,
                            CurrentUser currentUser) {
        this.inviteService = inviteService;
        this.milestoneService = milestoneService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "我的邀请概览", description = "首次访问自动生成邀请码；返回进度、奖励口径与生效规则")
    @GetMapping("/summary")
    public Result<InviteSummaryVO> summary() {
        return Result.ok(inviteService.summary(currentUser.requireUserId()));
    }

    @Operation(summary = "我的邀请记录", description = "按绑定时间倒序，被邀请人昵称脱敏")
    @GetMapping("/relations")
    public Result<PageResult<InviteRelationVO>> relations(@RequestParam(required = false) String status,
                                                          @RequestParam(required = false) Long pageNum,
                                                          @RequestParam(required = false) Long pageSize) {
        return Result.ok(inviteService.relations(currentUser.requireUserId(), status, pageNum, pageSize));
    }

    @Operation(summary = "我的奖励明细", description = "含待发放/已到账/发放失败/已跳过/已回退，最多 100 条")
    @GetMapping("/rewards")
    public Result<List<InviteRewardVO>> rewards(@RequestParam(required = false) String status) {
        return Result.ok(inviteService.rewards(currentUser.requireUserId(), status));
    }

    @Operation(summary = "补绑邀请码", description = "注册时未填时使用；限注册 7 天内、无完成订单、仅一次")
    @PostMapping("/bind")
    public Result<Map<String, Object>> bind(@RequestBody Map<String, Object> body,
                                            HttpServletRequest request) {
        long uid = currentUser.requireUserId();
        Object code = body.get("code");
        return Result.ok(inviteService.bindManually(uid,
                code == null ? null : String.valueOf(code), RegisterIpLimiter.from(request)));
    }

    @Operation(summary = "校验邀请码", description = "公开接口：注册页实时提示，不返回邀请人敏感信息")
    @GetMapping("/validate")
    public Result<Map<String, Object>> validate(@RequestParam String code) {
        return Result.ok(inviteService.validateCode(code));
    }

    @Operation(summary = "阶梯奖励进度", description = "各阶梯的门槛、达成与到账状态")
    @GetMapping("/milestones")
    public Result<List<InviteMilestoneVO>> milestones() {
        return Result.ok(milestoneService.progress(currentUser.requireUserId()));
    }

    @Operation(summary = "邀请排行榜", description = "按有效邀请人数倒序，昵称脱敏，标记当前用户")
    @GetMapping("/ranking")
    public Result<List<InviteRankingVO>> ranking(@RequestParam(required = false) Integer limit) {
        return Result.ok(milestoneService.ranking(currentUser.requireUserId(),
                limit == null ? 10 : limit));
    }
}
