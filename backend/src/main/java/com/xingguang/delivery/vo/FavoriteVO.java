package com.xingguang.delivery.vo;

import lombok.Data;

import java.time.LocalDateTime;

/** 收藏视图：目标图片 objectKey 已解析为可访问 URL。 */
@Data
public class FavoriteVO {

    private Long id;

    /** SHOP / DISH */
    private String targetType;

    private Long targetId;

    private String targetName;

    /** 已解析的可访问图片 URL */
    private String targetImg;

    private Long shopId;

    private LocalDateTime createdAt;
}
