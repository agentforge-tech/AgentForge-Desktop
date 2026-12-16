package com.agentforge.backend.modules.gateway.route;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 进程内亲和存储：ConcurrentHashMap + 滑动 TTL + 容量上限，重启即丢失；生产默认使用 MySQL 扩展实现。 */
public class InMemorySessionAffinityStore implements SessionAffinityStore {

    private static final int MAX_ENTRIES = 100_000;

    private final ConcurrentHashMap<String, Entry> cache =
            new ConcurrentHashMap<String, Entry>();

    private static final class Entry {
        private final Long channelId;
        private volatile long expireAt;
        private volatile long lastAccessAt;

        private Entry(Long channelId, long expireAt, long lastAccessAt) {
            this.channelId = channelId;
            this.expireAt = expireAt;
            this.lastAccessAt = lastAccessAt;
        }
    }

    @Override
    public Long get(String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        long now = System.currentTimeMillis();
        Entry entry = cache.get(key);
        if (entry == null) {
            return null;
        }
        if (entry.expireAt <= now) {
            cache.remove(key, entry);
            return null;
        }
        entry.lastAccessAt = now;
        return entry.channelId;
    }

    @Override
    public void bindIfAbsent(String key, Long channelId, long ttlMs) {
        if (key == null || key.isEmpty() || channelId == null || ttlMs <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        cache.compute(
                key,
                (k, old) -> {
                    if (old == null || old.expireAt <= now) {
                        return new Entry(channelId, now + ttlMs, now);
                    }
                    old.lastAccessAt = now;
                    return old;
                });
        evictIfNeeded(now);
    }

    @Override
    public void touch(String key, long ttlMs) {
        if (key == null || key.isEmpty() || ttlMs <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        cache.computeIfPresent(
                key,
                (k, entry) -> {
                    if (entry.expireAt <= now) {
                        return null;
                    }
                    entry.expireAt = now + ttlMs;
                    entry.lastAccessAt = now;
                    return entry;
                });
    }

    @Override
    public boolean removeIfBound(String key, Long channelId) {
        if (key == null || key.isEmpty() || channelId == null) {
            return false;
        }
        Entry entry = cache.get(key);
        return entry != null
                && channelId.equals(entry.channelId)
                && cache.remove(key, entry);
    }

    @Override
    public void remove(String key) {
        if (key != null && !key.isEmpty()) {
            cache.remove(key);
        }
    }

    private void evictIfNeeded(long now) {
        if (cache.size() <= MAX_ENTRIES) {
            return;
        }
        Iterator<Map.Entry<String, Entry>> iterator = cache.entrySet().iterator();
        while (iterator.hasNext()) {
            if (iterator.next().getValue().expireAt <= now) {
                iterator.remove();
            }
        }
        while (cache.size() > MAX_ENTRIES) {
            String oldestKey = null;
            long oldestAccess = Long.MAX_VALUE;
            for (Map.Entry<String, Entry> item : cache.entrySet()) {
                long access = item.getValue().lastAccessAt;
                if (access < oldestAccess) {
                    oldestAccess = access;
                    oldestKey = item.getKey();
                }
            }
            if (oldestKey == null) {
                return;
            }
            cache.remove(oldestKey);
        }
    }
}
