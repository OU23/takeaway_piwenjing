package com.xingguang.delivery.vo;

import lombok.Data;

import java.time.LocalDateTime;

/** 邀请关系展示对象：用户端看脱敏昵称，后台看双方昵称与奖励明细。 */
@Data
public class InviteRelationVO {

    private Long id;

    private Long inviterId;
    private String inviterName;

    private Long inviteeId;
    private String inviteeName;

    private String inviteCode;

    /** REGISTER / MANUAL */
    private String bindSource;

    /** BOUND / REWARDED / REVOKED / INVALID */
    private String status;
    private String statusLabel;

    /** 该关系下邀请人已到账金额（分） */
    private Integer inviterReward;

    /** 该关系下被邀请人已到账金额（分） */
    private Integer inviteeReward;

    private LocalDateTime createdAt;
    private LocalDateTime rewardAt;
    private String revokeReason;
}
