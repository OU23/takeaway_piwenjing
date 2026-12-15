package com.xingguang.delivery.vo;

import lombok.Data;

import java.time.LocalDateTime;

/** 阶梯奖励进度：用户端展示「已达成 / 待解锁」与到账状态。 */
@Data
public class InviteMilestoneVO {

    private Long id;
    private Integer threshold;
    private String name;
    private Integer reward;
    private Boolean enabled;

    /** 当前有效邀请人数（已回退不计），前端进度条必须用这个值 */
    private Integer currentCount;

    /** 当前邀请人数是否已达到门槛 */
    private Boolean achieved;

    /** 该阶梯奖励是否已发放 */
    private Boolean granted;

    private LocalDateTime grantedAt;
}
