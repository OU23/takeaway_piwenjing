package com.xingguang.delivery.controller;

import com.xingguang.delivery.common.Result;
import com.xingguang.delivery.service.CsService;
import com.xingguang.delivery.support.CurrentUser;
import com.xingguang.delivery.vo.CsConversationVO;
import com.xingguang.delivery.vo.CsMessageVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 在线客服（SRS 4.10）：用户端会话。
 *
 * <p>没有引入 WebSocket：消息量小、交互是「用户提问 → 客服回复」，
 * 用 afterId 增量轮询即可；后续若要实时在线状态，再在这两个接口之上补长连接，
 * 数据模型不用改。
 */
@Tag(name = "14 在线客服")
@RestController
@RequestMapping("/api/v1/cs")
public class CsController {

    private final CsService csService;
    private final CurrentUser currentUser;

    public CsController(CsService csService, CurrentUser currentUser) {
        this.csService = csService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "我的客服会话", description = "没有会话时自动创建并写入欢迎语；返回最近 50 条消息")
    @GetMapping("/conversation")
    public Result<CsConversationVO> conversation() {
        return Result.ok(csService.conversation(currentUser.requireUserId()));
    }

    @Operation(summary = "发送客服消息", description = "返回用户消息与智能客服应答，前端可直接追加")
    @PostMapping("/messages")
    public Result<Map<String, Object>> send(@RequestBody Map<String, Object> body) {
        long uid = currentUser.requireUserId();
        Object content = body.get("content");
        return Result.ok(csService.send(uid, content == null ? null : String.valueOf(content)));
    }

    @Operation(summary = "增量拉取消息", description = "afterId 为上次收到的最大消息 id；只返回新消息")
    @GetMapping("/messages")
    public Result<List<CsMessageVO>> messages(@RequestParam(required = false) Long afterId) {
        return Result.ok(csService.messages(currentUser.requireUserId(), afterId));
    }
}
