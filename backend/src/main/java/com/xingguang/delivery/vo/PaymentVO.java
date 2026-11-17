package com.xingguang.delivery.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 运营后台「支付流水」视图（P0-1 修复）。
 *
 * <p>只暴露列表展示字段。内部主键 id 保留（前端表格 key 使用），
 * 其余实体列（deleted 等）不外泄。
 */
@Data
public class PaymentVO {

    private Long id;
    private String payNo;
    private String orderNo;
    private String channel;
    /** 金额（分） */
    private Integer amount;
    /** WAIT / SUCCESS / FAIL / CLOSED / REFUNDED */
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime paidAt;
}
