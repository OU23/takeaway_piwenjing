package com.xingguang.delivery.support;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 单机内存兜底实现；开发默认使用，生产多实例必须切到 RedisStateStore。 */
@Component
@ConditionalOnProperty(prefix = "xingguang.redis", name = "enabled", havingValue = "false", matchIfMissing = true)
public class MemoryStateStore implements StateStore {

    private final Map<String, Value> values = new ConcurrentHashMap<>();
    private final Map<String, List<ZEntry>> zsets = new ConcurrentHashMap<>();
    private final Map<String, Long> zExpires = new ConcurrentHashMap<>();

    @Override
    public boolean distributed() {
        return false;
    }

    @Override
    public void set(String key, String value, Duration ttl) {
        values.put(key, new Value(value, expiresAt(ttl)));
    }

    @Override
    public String get(String key) {
        Value v = values.get(key);
        if (v == null) return null;
        if (v.expireAt <= System.currentTimeMillis()) {
            values.remove(key, v);
            return null;
        }
        return v.value;
    }

    @Override
    public String getAndDelete(String key) {
        Value v = values.remove(key);
        if (v == null) return null;
        if (v.expireAt <= System.currentTimeMillis()) return null;
        return v.value;
    }

    @Override
    public boolean setIfAbsent(String key, String value, Duration ttl) {
        String current = get(key);
        if (current != null) return false;
        Value candidate = new Value(value, expiresAt(ttl));
        return values.putIfAbsent(key, candidate) == null;
    }

    @Override
    public void delete(String key) {
        values.remove(key);
        zsets.remove(key);
        zExpires.remove(key);
    }

    @Override
    public void zAdd(String key, String member, double score) {
        List<ZEntry> list = zsets.computeIfAbsent(key, k -> new ArrayList<>());
        synchronized (list) {
            list.removeIf(e -> e.member.equals(member));
            list.add(new ZEntry(member, score));
        }
    }

    @Override
    public void zRemoveRangeByScore(String key, double min, double max) {
        List<ZEntry> list = zsets.get(key);
        if (list == null) return;
        synchronized (list) {
            list.removeIf(e -> e.score >= min && e.score <= max);
        }
    }

    @Override
    public long zCard(String key) {
        Long expireAt = zExpires.get(key);
        if (expireAt != null && expireAt <= System.currentTimeMillis()) {
            zsets.remove(key);
            zExpires.remove(key);
            return 0;
        }
        List<ZEntry> list = zsets.get(key);
        if (list == null) return 0;
        synchronized (list) {
            return list.size();
        }
    }

    @Override
    public void expire(String key, Duration ttl) {
        zExpires.put(key, expiresAt(ttl));
    }

    @Override
    public boolean tryWindow(String key, String member, long now, long cutoff, int limit, Duration ttl) {
        List<ZEntry> list = zsets.computeIfAbsent(key, k -> new ArrayList<>());
        synchronized (list) {
            list.removeIf(e -> e.score < cutoff);
            if (list.size() >= limit) {
                zExpires.put(key, expiresAt(ttl));
                return false;
            }
            list.removeIf(e -> e.member.equals(member));
            list.add(new ZEntry(member, now));
            zExpires.put(key, expiresAt(ttl));
            return true;
        }
    }

    private long expiresAt(Duration ttl) {
        return System.currentTimeMillis() + ttl.toMillis();
    }

    private record Value(String value, long expireAt) {
    }

    private record ZEntry(String member, double score) {
    }
}
