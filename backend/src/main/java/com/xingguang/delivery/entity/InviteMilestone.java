package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 邀请阶梯配置（SRS 4.6 增强）：达到邀请人数门槛时给邀请人额外奖励。 */
@Data
@TableName("invite_milestone")
public class InviteMilestone {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 邀请人数门槛 */
    private Integer threshold;

    private String name;

    /** 达标奖励（分，仅邀请人） */
    private Integer reward;

    private Integer enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
