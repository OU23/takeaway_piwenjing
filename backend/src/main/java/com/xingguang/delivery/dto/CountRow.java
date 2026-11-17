package com.xingguang.delivery.dto;

import lombok.Data;

/**
 * 通用「分组计数」行：{@code SELECT shop_id AS id, COUNT(*) AS cnt ... GROUP BY shop_id}。
 *
 * <p>用于把「循环里逐家门店 selectCount」的 N+1 改成一次 GROUP BY（缺陷 N-08）。
 */
@Data
public class CountRow {

    /** 分组键，如 shop_id */
    private Long id;

    /** 该组的行数 */
    private Long cnt;
}
