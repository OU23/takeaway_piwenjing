package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 在线客服会话（SRS 4.10）：一个用户一条会话，客服在运营后台回复。
 *
 * <p>最后一条消息与未读数冗余在会话行上，后台会话列表一次查询即可渲染，
 * 不需要对消息表做 N 次子查询。
 */
@Data
@TableName("cs_conversation")
public class CsConversation {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long userId;
    private String userName;

    /** OPEN 进行中 / CLOSED 已结束 */
    private String status;

    private String lastMessage;

    /** 最后一条发送方 USER/AGENT/SYSTEM */
    private String lastSender;

    private LocalDateTime lastMessageAt;

    /** 客服未读（用户发消息累加） */
    private Integer unreadAdmin;

    /** 用户未读（客服回复累加，用户拉取消息后清零） */
    private Integer unreadUser;

    private LocalDateTime createdAt;
}
