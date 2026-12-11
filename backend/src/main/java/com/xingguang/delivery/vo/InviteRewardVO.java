package com.xingguang.delivery.vo;

import lombok.Data;

import java.time.LocalDateTime;

/** 邀请奖励明细展示对象：一条记录对应一个人、一次规则发放。 */
@Data
public class InviteRewardVO {

    private Long id;
    private Long relationId;

    /** 收款人 id（后台重试/追责需要） */
    private Long userId;

    private String ruleKey;
    private String ruleName;

    /** INVITER / INVITEE */
    private String role;
    private String roleLabel;

    private Integer amount;

    /** PENDING / GRANTED / FAILED / SKIPPED / REVOKED */
    private String status;
    private String statusLabel;

    /** 失败或跳过原因 */
    private String failReason;

    /** 实际扣回金额（分），仅 REVOKED 有值 */
    private Integer revokedAmount;

    private LocalDateTime grantAt;
    private LocalDateTime createdAt;

    /** 关联好友昵称（脱敏），便于在明细里对应到人 */
    private String friendName;
}
