package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.entity.AppUser;
import com.xingguang.delivery.entity.CsConversation;
import com.xingguang.delivery.entity.CsMessage;
import com.xingguang.delivery.mapper.AppUserMapper;
import com.xingguang.delivery.mapper.CsConversationMapper;
import com.xingguang.delivery.mapper.CsMessageMapper;
import com.xingguang.delivery.vo.CsConversationVO;
import com.xingguang.delivery.vo.CsMessageVO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 在线客服（SRS 4.10）。
 *
 * <p>模型是「一个用户一条会话 + 多轮消息」：用户端只关心自己的会话，
 * 客服侧在运营后台按会话列表逐条回复。消息不依赖 WebSocket，
 * 用 afterId 增量轮询即可——轮询间隔内只传新消息，代价远低于整段重拉。
 *
 * <p>智能客服「小星」按关键词做首轮应答，让用户不必干等人工；
 * 回复以 AGENT 身份入库（senderName 明确标注智能客服），
 * 人工客服在后台回复后同样是 AGENT，前端按 senderName 区分展示。
 */
@Service
public class CsService {

    /** 智能客服名称：与后台人工客服在同一 senderType 下靠名称区分 */
    public static final String BOT_NAME = "智能客服·小星";

    private static final String SENDER_USER = "USER";
    private static final String SENDER_AGENT = "AGENT";
    private static final String SENDER_SYSTEM = "SYSTEM";

    private static final int MAX_CONTENT = 500;
    private static final int RECENT_LIMIT = 50;

    private final CsConversationMapper conversationMapper;
    private final CsMessageMapper messageMapper;
    private final AppUserMapper appUserMapper;

    public CsService(CsConversationMapper conversationMapper, CsMessageMapper messageMapper,
                     AppUserMapper appUserMapper) {
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.appUserMapper = appUserMapper;
    }

    /** 用户端进入会话：返回会话资料 + 最近 50 条消息（时间正序）。 */
    @Transactional(rollbackFor = Exception.class)
    public CsConversationVO conversation(long userId) {
        CsConversation conv = ensureConversation(userId);
        List<CsMessage> latest = messageMapper.selectList(Wrappers.<CsMessage>lambdaQuery()
                .eq(CsMessage::getConversationId, conv.getId())
                .orderByDesc(CsMessage::getId)
                .last("LIMIT " + RECENT_LIMIT));
        Collections.reverse(latest);

        // 用户打开会话即视为已读，清掉服务端未读数
        if (conv.getUnreadUser() != null && conv.getUnreadUser() > 0) {
            conv.setUnreadUser(0);
            conversationMapper.updateById(conv);
        }

        CsConversationVO vo = toVO(conv);
        vo.setMessages(latest.stream().map(this::toVO).collect(Collectors.toList()));
        return vo;
    }

    /**
     * 发送消息：写入用户消息后立即生成一条智能客服应答。
     *
     * <p>返回用户消息与应答，前端直接追加到列表，不必等下一次轮询；
     * 若用户连发多条，前端以返回结果为准，轮询再补齐遗漏。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> send(long userId, String content) {
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            throw new BizException(10001, "请输入消息内容");
        }
        if (text.length() > MAX_CONTENT) {
            throw new BizException(10001, "单条消息最多 " + MAX_CONTENT + " 字");
        }

        CsConversation conv = ensureConversation(userId);
        AppUser user = appUserMapper.selectById(userId);
        String userName = user == null || user.getNickname() == null || user.getNickname().isBlank()
                ? "星光用户" : user.getNickname();

        CsMessage userMsg = insertMessage(conv.getId(), SENDER_USER, userName, text);
        touch(conv, SENDER_USER, text, true, false);

        CsMessage replyMsg = insertMessage(conv.getId(), SENDER_AGENT, BOT_NAME, autoReply(text));
        touch(conv, SENDER_AGENT, replyMsg.getContent(), false, true);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("conversationId", conv.getId());
        result.put("userMessage", toVO(userMsg));
        result.put("reply", toVO(replyMsg));
        return result;
    }

    /** 增量拉取：只取 afterId 之后的消息，供前端 5 秒轮询。 */
    public List<CsMessageVO> messages(long userId, Long afterId) {
        CsConversation conv = conversationMapper.selectOne(Wrappers.<CsConversation>lambdaQuery()
                .eq(CsConversation::getUserId, userId));
        if (conv == null) {
            return Collections.emptyList();
        }
        long cursor = afterId == null ? 0L : afterId;
        List<CsMessage> list = messageMapper.selectList(Wrappers.<CsMessage>lambdaQuery()
                .eq(CsMessage::getConversationId, conv.getId())
                .gt(CsMessage::getId, cursor)
                .orderByAsc(CsMessage::getId));

        if (conv.getUnreadUser() != null && conv.getUnreadUser() > 0) {
            conv.setUnreadUser(0);
            conversationMapper.updateById(conv);
        }
        return list.stream().map(this::toVO).collect(Collectors.toList());
    }

    /**
     * 人工客服回复（运营后台调用）：以当前管理员名作为 senderName 入库。
     * 回复后客服未读清零、用户未读 +1，用户端下一次轮询即可看到。
     */
    @Transactional(rollbackFor = Exception.class)
    public CsMessageVO agentReply(long conversationId, String agentName, String content) {
        CsConversation conv = conversationMapper.selectById(conversationId);
        if (conv == null) {
            throw new BizException(10001, "会话不存在");
        }
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            throw new BizException(10001, "请输入回复内容");
        }
        if (text.length() > MAX_CONTENT) {
            throw new BizException(10001, "单条回复最多 " + MAX_CONTENT + " 字");
        }
        CsMessage msg = insertMessage(conversationId, SENDER_AGENT, agentName, text);
        conv.setUnreadAdmin(0);
        touch(conv, SENDER_AGENT, text, false, true);
        return toVO(msg);
    }

    /** 取会话，没有则创建并写入欢迎语；并发创建由 uk_user 兜底后重查。 */
    private CsConversation ensureConversation(long userId) {
        CsConversation conv = conversationMapper.selectOne(Wrappers.<CsConversation>lambdaQuery()
                .eq(CsConversation::getUserId, userId));
        if (conv != null) {
            return conv;
        }
        AppUser user = appUserMapper.selectById(userId);
        CsConversation row = new CsConversation();
        row.setUserId(userId);
        row.setUserName(user == null || user.getNickname() == null || user.getNickname().isBlank()
                ? "星光用户" : user.getNickname());
        row.setStatus("OPEN");
        row.setUnreadAdmin(0);
        row.setUnreadUser(0);
        row.setCreatedAt(LocalDateTime.now());
        try {
            conversationMapper.insert(row);
        } catch (DuplicateKeyException ignored) {
            // 并发下另一请求已创建：以库里那条为准
            return conversationMapper.selectOne(Wrappers.<CsConversation>lambdaQuery()
                    .eq(CsConversation::getUserId, userId));
        }

        String welcome = "您好，我是智能客服小星。配送、退款、订单、账号问题都可以直接问我；"
                + "需要人工客服请回复「人工」，人工在线时间 09:00-22:00。";
        CsMessage msg = insertMessage(row.getId(), SENDER_AGENT, BOT_NAME, welcome);
        touch(row, SENDER_AGENT, msg.getContent(), false, true);
        return row;
    }

    private CsMessage insertMessage(long conversationId, String senderType, String senderName, String content) {
        CsMessage m = new CsMessage();
        m.setConversationId(conversationId);
        m.setSenderType(senderType);
        m.setSenderName(senderName);
        m.setContent(content);
        m.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(m);
        return m;
    }

    /** 更新会话摘要与未读数，会话列表无需回表消息。 */
    private void touch(CsConversation conv, String senderType, String content, boolean incAdmin, boolean incUser) {
        conv.setLastMessage(content.length() > 200 ? content.substring(0, 200) : content);
        conv.setLastSender(senderType);
        conv.setLastMessageAt(LocalDateTime.now());
        if (incAdmin) {
            conv.setUnreadAdmin((conv.getUnreadAdmin() == null ? 0 : conv.getUnreadAdmin()) + 1);
        }
        if (incUser) {
            conv.setUnreadUser((conv.getUnreadUser() == null ? 0 : conv.getUnreadUser()) + 1);
        }
        conversationMapper.updateById(conv);
    }

    /**
     * 关键词应答：先答具体问题，最后才判断「人工」。
     * 顺序很关键——「客服你好，我要退款」应走退款流程，而不是直接转人工。
     */
    private String autoReply(String content) {
        String c = content == null ? "" : content.toLowerCase(Locale.ROOT);
        if (containsAny(c, "退款", "退钱", "售后", "退单")) {
            return "退款路径：订单详情 → 申请退款。商家未接单秒退；已接单需商家确认，最长 24 小时自动同意。"
                    + "余额即时到账，支付宝/微信 1-3 个工作日。需要我帮您看具体订单，请补充订单号。";
        }
        if (containsAny(c, "超时", "没到", "迟到", "多久", "送到", "还没送")) {
            return "我先帮您看配送进度：订单详情可以查看骑手位置与预计送达时间。"
                    + "若超过预计时间 15 分钟仍未送达，回复「人工」可提交超时补偿，平台核实后处理。";
        }
        if (containsAny(c, "地址", "改地址", "位置", "送到哪")) {
            return "骑手接单前，可在订单详情直接修改地址；接单后请联系骑手协商，"
                    + "跨区或距离明显变化可能产生配送费差额。";
        }
        if (containsAny(c, "发票", "开票", "报销")) {
            return "订单完成后 30 天内，在订单详情 → 申请发票填写抬头与邮箱，电子发票 24 小时内发送；超期可回复「人工」补开。";
        }
        if (containsAny(c, "优惠", "券", "红包", "满减", "折扣")) {
            return "优惠券需要满足门槛金额、适用门店与有效期。下单页会自动筛选可用券，不可用的券会标注具体原因。";
        }
        if (containsAny(c, "密码", "登录", "手机号", "账号", "注销")) {
            return "账号问题：修改手机号走「我的 → 设置 → 账号与安全」；忘记密码在登录页用绑定手机号收验证码重置。"
                    + "注销账号需要人工核验，请回复「人工」。";
        }
        if (containsAny(c, "人工", "投诉", "客服", "转接")) {
            return "已为您登记转人工，人工客服在线时间 09:00-22:00，非工作时间会在次日优先回复。"
                    + "等待期间您可以先描述订单号与具体问题，我帮您预判处理方案。";
        }
        return "已收到您的问题。您可以补充订单号或具体情况，我帮您进一步核实；需要人工客服请直接回复「人工」。";
    }

    private boolean containsAny(String text, String... keys) {
        for (String k : keys) {
            if (text.contains(k)) {
                return true;
            }
        }
        return false;
    }

    private CsConversationVO toVO(CsConversation c) {
        CsConversationVO vo = new CsConversationVO();
        vo.setId(c.getId());
        vo.setUserName(c.getUserName());
        vo.setStatus(c.getStatus());
        vo.setLastMessage(c.getLastMessage());
        vo.setLastSender(c.getLastSender());
        vo.setLastMessageAt(c.getLastMessageAt());
        vo.setUnreadAdmin(c.getUnreadAdmin());
        vo.setUnreadUser(c.getUnreadUser());
        vo.setCreatedAt(c.getCreatedAt());
        return vo;
    }

    private CsMessageVO toVO(CsMessage m) {
        CsMessageVO vo = new CsMessageVO();
        vo.setId(m.getId());
        vo.setSenderType(m.getSenderType());
        vo.setSenderName(m.getSenderName());
        vo.setContent(m.getContent());
        vo.setCreatedAt(m.getCreatedAt());
        return vo;
    }
}
