package com.xingguang.delivery.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 客服会话展示对象。
 *
 * <p>用户端进入会话时一次性返回最近消息（messages），
 * 后续轮询只取增量；后台列表页不填充 messages，避免多余数据。
 */
@Data
public class CsConversationVO {

    private Long id;
    private String userName;
    private String status;
    private String lastMessage;
    private String lastSender;
    private LocalDateTime lastMessageAt;
    private Integer unreadAdmin;
    private Integer unreadUser;
    private LocalDateTime createdAt;

    /** 最近消息，仅用户端会话详情返回 */
    private List<CsMessageVO> messages;
}
