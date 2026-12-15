package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 邀请关系（SRS 4.6）：invitee_id 唯一，保证一个用户只会被绑定一次。
 *
 * <p>重复邀请的处理策略：后来者不覆盖、不报错，业务层捕获唯一键冲突后
 * 返回「已绑定过其他邀请」——对用户是一次无效点击，对数据是没有脏写入。
 */
@Data
@TableName("invite_relation")
public class InviteRelation {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long inviterId;
    private Long inviteeId;

    /** 使用的邀请码快照：码后续作废也不影响历史可追溯 */
    private String inviteCode;

    /** 注册来源 IP（风控留痕，后台可见） */
    private String registerIp;

    /** REGISTER 注册时绑定 / MANUAL 注册后补绑 */
    private String bindSource;

    /** BOUND 已绑定 / REWARDED 已发奖 / REVOKED 已回退 / INVALID 无效 */
    private String status;

    private LocalDateTime rewardAt;
    private LocalDateTime revokeAt;
    private String revokeReason;
    private LocalDateTime createdAt;
}
