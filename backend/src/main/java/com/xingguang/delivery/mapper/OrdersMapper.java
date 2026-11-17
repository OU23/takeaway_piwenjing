package com.xingguang.delivery.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xingguang.delivery.dto.CountRow;
import com.xingguang.delivery.entity.Orders;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface OrdersMapper extends BaseMapper<Orders> {

    /**
     * P0-4 / N-09：订单状态条件流转（CAS）——仅当当前状态仍为 from 时才推进到 to，
     * 防止两个并发请求把同一订单推进两次（如并发取消导致重复退款）。
     *
     * <p>流转到「待取餐」要同时下发取餐码、流转到「已完成」要同时写完成时间。
     * 早先是「CAS 改状态 + 再 updateById 补字段」两步，第二步没有状态条件；
     * 现在附加字段与状态在同一条语句落地，为 null 时不出现在 SET 中（不会把已有值擦成 null）。
     *
     * @return 1 表示抢到流转权；0 表示状态已被其他请求改变
     */
    @Update("<script>UPDATE orders SET status = #{to}" +
            "<if test='pickupCode != null'>, pickup_code = #{pickupCode}</if>" +
            "<if test='finishedAt != null'>, finished_at = #{finishedAt}</if>" +
            " WHERE id = #{id} AND status = #{from} AND deleted = 0</script>")
    int transitionStatus(@Param("id") Long id, @Param("from") String from, @Param("to") String to,
                         @Param("pickupCode") String pickupCode,
                         @Param("finishedAt") LocalDateTime finishedAt);

    /**
     * P0-4：取消订单的条件更新（CAS + 写入取消原因），用于用户取消与后台强制取消。
     *
     * @return 1 表示抢到取消权；0 表示订单已被其他请求处理
     */
    @Update("UPDATE orders SET status = #{to}, cancel_reason = #{reason} " +
            "WHERE id = #{id} AND status = #{from} AND deleted = 0")
    int cancelIfStatus(@Param("id") Long id, @Param("from") String from,
                       @Param("to") String to, @Param("reason") String reason);

    /**
     * 按门店分组统计订单数（N-08）：把「每家门店一次 selectCount」压成一次查询。
     * 手写 SQL 不会自动带全局逻辑删除条件，这里显式写 {@code deleted = 0}。
     */
    @Select("SELECT shop_id AS id, COUNT(*) AS cnt FROM orders WHERE deleted = 0 GROUP BY shop_id")
    List<CountRow> countGroupByShop();

    /**
     * 按订单 id 批量统计明细条数（N-08）：骑手任务列表要展示「几件商品」，
     * 原先每单一次 selectCount，改为一次 GROUP BY 后内存匹配。
     */
    @Select("<script>SELECT order_id AS id, COUNT(*) AS cnt FROM order_item " +
            "WHERE deleted = 0 AND order_id IN " +
            "<foreach collection='orderIds' item='oid' open='(' separator=',' close=')'>#{oid}</foreach> " +
            "GROUP BY order_id</script>")
    List<CountRow> countItemsByOrderIds(@Param("orderIds") Collection<Long> orderIds);
}
