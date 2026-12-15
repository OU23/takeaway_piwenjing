package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 阶梯奖励发放记录（SRS 4.6 增强）。
 *
 * <p>{@code uk_user_milestone(user_id, milestone_id)} 是幂等闸门：
 * 达标回调可能因并发或重试被多次触发，先插记录再加余额，只发一次。
 */
@Data
@TableName("invite_milestone_grant")
public class InviteMilestoneGrant {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 达标邀请人 */
    private Long userId;

    private Long milestoneId;

    /** 达标时的门槛快照，运营改配置后历史记录仍可解释 */
    private Integer threshold;

    private Integer amount;

    /** GRANTED / REVOKED */
    private String status;

    private LocalDateTime grantedAt;
    private LocalDateTime revokedAt;
    private String revokeReason;
    private LocalDateTime createdAt;
}
