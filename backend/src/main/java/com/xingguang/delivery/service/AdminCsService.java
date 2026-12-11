package com.xingguang.delivery.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.xingguang.delivery.common.BizException;
import com.xingguang.delivery.common.PageResult;
import com.xingguang.delivery.entity.AdminUser;
import com.xingguang.delivery.entity.CsConversation;
import com.xingguang.delivery.entity.CsMessage;
import com.xingguang.delivery.mapper.CsConversationMapper;
import com.xingguang.delivery.mapper.CsMessageMapper;
import com.xingguang.delivery.support.CurrentAdmin;
import com.xingguang.delivery.vo.CsConversationVO;
import com.xingguang.delivery.vo.CsMessageVO;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * 客服工作台（运营后台）：会话列表 / 消息流 / 人工回复。
 *
 * <p>与用户端 CsService 共用同一套表，后台按 lastMessageAt 倒序查看，
 * 未读数为用户侧发来但客服尚未打开的数量；回复后该值清零。
 */
@Service
public class AdminCsService {

    /** 单次最多拉取的消息数，避免超长会话把接口拖慢 */
    private static final int MAX_MESSAGES = 200;

    private final CsConversationMapper conversationMapper;
    private final CsMessageMapper messageMapper;
    private final CsService csService;
    private final CurrentAdmin currentAdmin;

    public AdminCsService(CsConversationMapper conversationMapper, CsMessageMapper messageMapper,
                          CsService csService, CurrentAdmin currentAdmin) {
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.csService = csService;
        this.currentAdmin = currentAdmin;
    }

    /** 会话列表：按最后消息时间倒序；支持状态与关键字（昵称/最后消息）筛选。 */
    public PageResult<CsConversationVO> conversations(String status, String keyword,
                                                      Long pageNum, Long pageSize) {
        long pn = PageResult.normalizePageNum(pageNum);
        long ps = PageResult.normalizePageSize(pageSize);

        var q = Wrappers.<CsConversation>lambdaQuery()
                .orderByDesc(CsConversation::getLastMessageAt)
                .orderByDesc(CsConversation::getCreatedAt);
        String st = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!st.isEmpty() && !"ALL".equals(st)) {
            q.eq(CsConversation::getStatus, st);
        }
        String kw = keyword == null ? "" : keyword.trim();
        if (!kw.isEmpty()) {
            q.and(w -> w.like(CsConversation::getUserName, kw)
                    .or().like(CsConversation::getLastMessage, kw));
        }

        IPage<CsConversation> page = conversationMapper.selectPage(new Page<>(pn, ps), q);
        List<CsConversationVO> list = page.getRecords().stream()
                .map(this::toVO).collect(Collectors.toList());
        return PageResult.of(page.getTotal(), pn, ps, list);
    }

    /** 某个会话的消息流：按 id 正序，支持 afterId 增量。 */
    public List<CsMessageVO> messages(Long conversationId, Long afterId) {
        if (conversationId == null) {
            throw new BizException(10001, "缺少 conversationId");
        }
        CsConversation conv = conversationMapper.selectById(conversationId);
        if (conv == null) {
            throw new BizException(10001, "会话不存在");
        }
        long cursor = afterId == null ? 0L : afterId;
        return messageMapper.selectList(Wrappers.<CsMessage>lambdaQuery()
                        .eq(CsMessage::getConversationId, conversationId)
                        .gt(CsMessage::getId, cursor)
                        .orderByAsc(CsMessage::getId)
                        .last("LIMIT " + MAX_MESSAGES))
                .stream().map(this::toVO).collect(Collectors.toList());
    }

    /** 人工回复：以当前管理员名入库，用户端轮询后可见。 */
    public CsMessageVO reply(Long conversationId, String content) {
        if (conversationId == null) {
            throw new BizException(10001, "缺少 conversationId");
        }
        AdminUser admin = currentAdmin.user();
        String name = admin == null || admin.getName() == null || admin.getName().isBlank()
                ? "人工客服" : admin.getName();
        return csService.agentReply(conversationId, name, content);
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
