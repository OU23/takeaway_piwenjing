package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 邀请奖励明细（SRS 4.6）。
 *
 * <p>唯一键 (relation_id, rule_key, user_id) 是发放幂等的唯一依据：
 * 注册回调和首单回调可能因重试、并发被触发多次，先插入这条明细，
 * 插入成功才加余额——插入失败说明已经发过，直接返回。
 *
 * <p>金额单位是分，与 app_user.balance 一致。
 */
@Data
@TableName("invite_reward")
public class InviteReward {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long relationId;

    /** 发放时命中的规则 key，冗余便于按规则统计 */
    private String ruleKey;

    /** 收款人：邀请人或被邀请人 */
    private Long userId;

    /** INVITER 邀请人 / INVITEE 被邀请人 */
    private String role;

    /** 奖励金额（分） */
    private Integer amount;

    /** PENDING / GRANTED / FAILED / SKIPPED / REVOKED */
    private String status;

    /** 失败或跳过原因：用户不存在、达到每日上限等 */
    private String failReason;

    private LocalDateTime grantAt;

    /** 实际扣回金额（分）：余额不足时小于 amount */
    private Integer revokedAmount;

    private LocalDateTime revokeAt;
    private String revokeReason;

    private LocalDateTime createdAt;
}
