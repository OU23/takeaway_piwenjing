package com.xingguang.delivery.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xingguang.delivery.entity.Payment;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

public interface PaymentMapper extends BaseMapper<Payment> {

    /**
     * P0-4：支付单条件结算——仅当状态仍为 WAIT 时才置为 SUCCESS，天然幂等。
     *
     * @return 1 表示本次请求抢到了结算权；0 表示已被其他并发请求结算
     */
    @Update("UPDATE payment SET status = 'SUCCESS', trade_no = #{tradeNo}, paid_at = NOW() " +
            "WHERE pay_no = #{payNo} AND status = 'WAIT' AND deleted = 0")
    int settleIfWait(@Param("payNo") String payNo, @Param("tradeNo") String tradeNo);

    /**
     * P0-4：支付单条件退款——仅当状态仍为 SUCCESS 时才置为 REFUNDED，防止并发重复退款。
     *
     * @return 1 表示本次请求抢到了退款权；0 表示已被其他并发请求退款
     */
    @Update("UPDATE payment SET status = 'REFUNDED', refunded_at = NOW() " +
            "WHERE pay_no = #{payNo} AND status = 'SUCCESS' AND deleted = 0")
    int refundIfSuccess(@Param("payNo") String payNo);
}
