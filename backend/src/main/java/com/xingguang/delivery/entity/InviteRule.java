package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 邀请奖励规则（SRS 4.6）：金额与上限全部可配，运营后台可改。
 *
 * <p>上限只限制「邀请人」侧的发放次数：被邀请人是一次性收益，
 * 不存在刷自己的问题；限制邀请人才是防批量小号的核心。
 */
@Data
@TableName("invite_rule")
public class InviteRule {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** REGISTER_REWARD / FIRST_ORDER_REWARD */
    private String ruleKey;

    private String name;

    /** REGISTER 注册 / FIRST_ORDER 首单完成 */
    private String triggerType;

    /** 邀请人奖励（分） */
    private Integer inviterReward;

    /** 被邀请人奖励（分） */
    private Integer inviteeReward;

    /** 邀请人每日可获奖励次数，0=不限 */
    private Integer dailyLimit;

    /** 邀请人累计可获奖励次数，0=不限 */
    private Integer totalLimit;

    private Integer enabled;
    private LocalDateTime updatedAt;
}
