package com.xingguang.delivery.support;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;

/** Redis 实现：多实例共享验证码、一次性凭证与滑动窗口。 */
@Component
@ConditionalOnProperty(prefix = "xingguang.redis", name = "enabled", havingValue = "true")
public class RedisStateStore implements StateStore {

    private static final String PREFIX = "xg:state:";

    private static final DefaultRedisScript<String> GET_DELETE_SCRIPT = new DefaultRedisScript<>(
            "local v = redis.call('GET', KEYS[1]); if v then redis.call('DEL', KEYS[1]); end; return v;",
            String.class);

    private static final DefaultRedisScript<Long> WINDOW_SCRIPT = new DefaultRedisScript<>(
            "redis.call('ZREMRANGEBYSCORE', KEYS[1], 0, ARGV[1]); " +
            "local c = redis.call('ZCARD', KEYS[1]); " +
            "if c >= tonumber(ARGV[2]) then return 0; end; " +
            "redis.call('ZADD', KEYS[1], ARGV[3], ARGV[4]); " +
            "redis.call('EXPIRE', KEYS[1], ARGV[5]); " +
            "return 1;", Long.class);

    private final StringRedisTemplate redis;

    public RedisStateStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public boolean distributed() {
        return true;
    }

    @Override
    public void set(String key, String value, Duration ttl) {
        redis.opsForValue().set(k(key), value, ttl);
    }

    @Override
    public String get(String key) {
        return redis.opsForValue().get(k(key));
    }

    @Override
    public String getAndDelete(String key) {
        return redis.execute(GET_DELETE_SCRIPT, Collections.singletonList(k(key)));
    }

    @Override
    public boolean setIfAbsent(String key, String value, Duration ttl) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(k(key), value, ttl));
    }

    @Override
    public void delete(String key) {
        redis.delete(k(key));
    }

    @Override
    public void zAdd(String key, String member, double score) {
        redis.opsForZSet().add(k(key), member, score);
    }

    @Override
    public void zRemoveRangeByScore(String key, double min, double max) {
        redis.opsForZSet().removeRangeByScore(k(key), min, max);
    }

    @Override
    public long zCard(String key) {
        Long n = redis.opsForZSet().zCard(k(key));
        return n == null ? 0 : n;
    }

    @Override
    public void expire(String key, Duration ttl) {
        redis.expire(k(key), ttl);
    }

    @Override
    public boolean tryWindow(String key, String member, long now, long cutoff, int limit, Duration ttl) {
        Long ok = redis.execute(WINDOW_SCRIPT, Collections.singletonList(k(key)),
                String.valueOf(cutoff), String.valueOf(limit), String.valueOf(now),
                member, String.valueOf(Math.max(1, ttl.getSeconds())));
        return ok != null && ok == 1L;
    }

    private String k(String key) {
        return key.startsWith(PREFIX) ? key : PREFIX + key;
    }
}
