package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客服消息（SRS 4.10）。
 *
 * <p>id 由雪花算法生成、趋势递增，前端轮询用 afterId 做增量游标，
 * 只取新消息追加到列表末尾，避免整段重渲染造成滚动位置跳动。
 */
@Data
@TableName("cs_message")
public class CsMessage {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long conversationId;

    /** USER 用户 / AGENT 客服（含智能客服） / SYSTEM 系统 */
    private String senderType;

    /** 发送方名称快照：用户昵称 / 客服名 / 系统 */
    private String senderName;

    private String content;
    private LocalDateTime createdAt;
}
