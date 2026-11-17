package com.xingguang.delivery.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xingguang.delivery.entity.Orders;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

public interface OrdersMapper extends BaseMapper<Orders> {

    /**
     * P0-4：订单状态条件流转（CAS）——仅当当前状态仍为 from 时才推进到 to，
     * 防止两个并发请求把同一订单推进两次（如并发取消导致重复退款）。
     *
     * @return 1 表示抢到流转权；0 表示状态已被其他请求改变
     */
    @Update("UPDATE orders SET status = #{to} " +
            "WHERE id = #{id} AND status = #{from} AND deleted = 0")
    int transitionStatus(@Param("id") Long id, @Param("from") String from, @Param("to") String to);

    /**
     * P0-4：取消订单的条件更新（CAS + 写入取消原因），用于用户取消与后台强制取消。
     *
     * @return 1 表示抢到取消权；0 表示订单已被其他请求处理
     */
    @Update("UPDATE orders SET status = #{to}, cancel_reason = #{reason} " +
            "WHERE id = #{id} AND status = #{from} AND deleted = 0")
    int cancelIfStatus(@Param("id") Long id, @Param("from") String from,
                       @Param("to") String to, @Param("reason") String reason);
}
