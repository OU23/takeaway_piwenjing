package com.xingguang.delivery.common;

/**
 * 业务错误码中与「身份」相关的固定值。
 *
 * <p>为什么单独抽出来：四端（用户 / 商家 / 运营 / 骑手）原先各自抛 11001 或 401，
 * 前端拦截器只能认其中一种，导致骑手令牌过期时只弹 toast、不跳登录页，
 * 页面停在原地反复报错（缺陷 N-07）。这里收敛为一个来源，前后端共用同一约定。
 */
public final class ErrorCode {

    /**
     * 未登录 / 令牌缺失 / 令牌失效：四端统一使用。
     * <p>前端收到此码即清理对应端的会话并跳登录页，不展示 toast。
     */
    public static final int UNAUTHORIZED = 11001;

    /** 已登录但当前角色无此操作权限（不要用它表示未登录，否则前端会误跳登录） */
    public static final int FORBIDDEN = 403;

    private ErrorCode() {
    }
}
