package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 邀请码（SRS 4.6）：一人一码，首次进入邀请页时生成。
 *
 * <p>码表与关系表分开：码是「入口凭证」，关系是「事实记录」。
 * 改码不影响历史关系，历史关系里也冗余了当时的码快照。
 */
@Data
@TableName("invite_code")
public class InviteCode {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long userId;

    /** 8 位大写字母数字，字符集去掉 I/O/0/1，避免口头传播时认错 */
    private String code;

    /** 累计成功邀请人数，冗余展示；准确值以 invite_relation 统计为准 */
    private Integer inviteCount;

    private LocalDateTime createdAt;
}
