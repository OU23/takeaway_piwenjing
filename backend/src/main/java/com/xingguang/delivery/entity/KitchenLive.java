package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 透明厨房直播状态（一店一行）。 */
@Data
@TableName("kitchen_live")
public class KitchenLive {

    @TableId(value = "shop_id", type = IdType.INPUT)
    private Long shopId;

    /** 直播播放地址（HLS / WebRTC） */
    private String streamUrl;

    private String coverImg;

    /** 0 未开播 / 1 直播中 / 2 暂停 */
    private Integer status;

    private LocalDateTime startedAt;
    private LocalDateTime updatedAt;
}
