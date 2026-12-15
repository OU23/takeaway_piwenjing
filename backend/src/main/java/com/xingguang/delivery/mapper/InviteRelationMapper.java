package com.xingguang.delivery.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xingguang.delivery.entity.InviteRelation;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

public interface InviteRelationMapper extends BaseMapper<InviteRelation> {

    /**
     * 邀请排行榜：按有效邀请人数倒序（已回退不计）。
     *
     * <p>返回 Map 而非 VO，因为聚合只用到两列；昵称在 Service 层批量回填，避免 N+1。
     */
    @Select("SELECT inviter_id, COUNT(*) AS invite_count FROM invite_relation " +
            "WHERE status <> 'REVOKED' GROUP BY inviter_id " +
            "ORDER BY invite_count DESC, inviter_id ASC LIMIT #{limit}")
    List<Map<String, Object>> ranking(@Param("limit") int limit);
}
