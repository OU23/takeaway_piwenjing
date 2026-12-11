package com.xingguang.delivery.vo;

import lombok.Data;

/** 邀请规则展示对象：金额单位分，前端负责转元展示。 */
@Data
public class InviteRuleVO {

    private Long id;
    private String ruleKey;
    private String name;

    /** REGISTER / FIRST_ORDER */
    private String triggerType;
    private String triggerLabel;

    private Integer inviterReward;
    private Integer inviteeReward;

    /** 0 表示不限 */
    private Integer dailyLimit;
    private Integer totalLimit;

    private Boolean enabled;
}
