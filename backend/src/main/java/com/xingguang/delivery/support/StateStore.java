package com.xingguang.delivery.support;

import java.time.Duration;

/**
 * 分布式状态存储抽象。
 *
 * <p>验证码、一次性凭证、注册限频都依赖「带 TTL 的短状态」。
 * 单机开发可回退内存实现；多实例部署必须开启 Redis 实现，
 * 否则每个实例各记各的，限频与一次性语义都会失效。
 */
public interface StateStore {

    /** 是否为跨实例共享实现 */
    boolean distributed();

    void set(String key, String value, Duration ttl);

    String get(String key);

    /** 读取并删除，用于验证码正确后的一次性消费 */
    String getAndDelete(String key);

    /** 不存在时写入；返回是否抢到 */
    boolean setIfAbsent(String key, String value, Duration ttl);

    void delete(String key);

    /** 有序集合写入，用于滑动窗口计数 */
    void zAdd(String key, String member, double score);

    /** 删除 score 在 [min, max] 的成员 */
    void zRemoveRangeByScore(String key, double min, double max);

    long zCard(String key);

    void expire(String key, Duration ttl);

    /** 原子滑动窗口占位：超限返回 false，否则写入一次并返回 true */
    boolean tryWindow(String key, String member, long now, long cutoff, int limit, Duration ttl);
}
