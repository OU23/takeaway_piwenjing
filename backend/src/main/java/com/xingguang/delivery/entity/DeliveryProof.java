package com.xingguang.delivery.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 骑手送达拍照凭证：一张订单可有多张，送达时随 DELIVERED 状态一起落库。 */
@Data
@TableName("order_delivery_proof")
public class DeliveryProof {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long orderId;
    /** proof/YYYYMM/UUID.jpg */
    private String objectKey;
    private LocalDateTime createdAt;
}
