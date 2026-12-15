package com.xingguang.delivery.vo;

import lombok.Data;

/** 邀请排行榜条目：昵称脱敏，前端用 me 字段高亮当前用户。 */
@Data
public class InviteRankingVO {

    private Integer rank;
    private Long userId;
    private String nickname;
    private Integer inviteCount;
    private Boolean me;
}
