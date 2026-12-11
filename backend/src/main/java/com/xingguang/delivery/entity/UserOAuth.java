package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 第三方账号绑定（SRS 9.1）。
 *
 * <p>只保存 openId 与昵称/头像快照，不保存第三方 token：
 * 平台 token 有效期短、随时可撤销，落库只会变成过期数据；需要时重新授权即可。
 */
@Data
@TableName("user_oauth")
public class UserOAuth {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long userId;

    /** apibot / wechat / qq / mock */
    private String provider;

    /** 平台用户唯一标识 */
    private String openId;

    /** 平台跨应用唯一标识，部分平台提供 */
    private String unionId;

    private String nickname;
    private String avatar;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
