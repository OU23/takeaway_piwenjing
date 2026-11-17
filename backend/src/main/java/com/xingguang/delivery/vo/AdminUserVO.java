package com.xingguang.delivery.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 运营后台「用户列表」视图（P0-1 修复）。
 *
 * <p>只暴露后台展示所需字段，绝不序列化 {@code passwordHash} / {@code email} 等敏感列。
 * 手机号在出网关前脱敏；查询仍可按明文手机号关键字过滤（过滤在服务端完成）。
 */
@Data
public class AdminUserVO {

    private Long id;
    private String username;
    private String nickname;
    private String avatar;
    /** 已脱敏手机号（138****1234） */
    private String phone;
    private String memberLevel;
    private Integer balance;
    private Integer growth;
    private LocalDateTime createdAt;
}
