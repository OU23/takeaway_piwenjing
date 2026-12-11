package com.xingguang.delivery.vo;

import lombok.Data;

import java.time.LocalDateTime;

/** 客服消息展示对象。 */
@Data
public class CsMessageVO {

    private Long id;

    /** USER / AGENT / SYSTEM */
    private String senderType;

    private String senderName;
    private String content;
    private LocalDateTime createdAt;
}
