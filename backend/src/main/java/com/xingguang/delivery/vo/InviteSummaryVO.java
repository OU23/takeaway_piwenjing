package com.xingguang.delivery.vo;

import lombok.Data;

import java.util.List;

/**
 * 邀请概览（SRS 4.6）：邀请码 + 进度 + 资金口径。
 *
 * <p>金额全部是「分」，前端统一除以 100 展示；
 * totalReward 只统计已到账（GRANTED）的金额，待发放与已回退分开给，
 * 避免用户看到「累计奖励」里混着还没到账甚至已被扣回的钱。
 */
@Data
public class InviteSummaryVO {

    /** 我的邀请码，没有时后端已自动生成 */
    private String code;

    /** 完整邀请链接：站内 /register?invite=CODE */
    private String inviteLink;

    /** 已绑定人数（含已回退历史） */
    private Integer invitedCount;

    /** 已发奖人数（relation=REWARDED） */
    private Integer rewardedCount;

    /** 已绑定待发奖人数（relation=BOUND，含发放失败待重试） */
    private Integer boundCount;

    /** 已回退人数（relation=REVOKED） */
    private Integer revokedCount;

    /** 已到账奖励（分） */
    private Integer totalReward;

    /** 待发放 / 失败待重试（分） */
    private Integer pendingReward;

    /** 已扣回奖励（分） */
    private Integer revokedReward;

    /** 今日剩余可获奖励次数，-1 表示不限 */
    private Integer dailyRemain;

    /** 当前生效的规则说明 */
    private List<InviteRuleVO> rules;
}
