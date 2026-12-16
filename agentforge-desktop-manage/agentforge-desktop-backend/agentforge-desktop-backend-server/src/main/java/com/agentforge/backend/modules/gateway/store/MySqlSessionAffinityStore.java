package com.agentforge.backend.modules.gateway.store;

import com.agentforge.backend.modules.gateway.dao.RouteAffinityDao;
import com.agentforge.backend.modules.gateway.domain.pojo.RouteAffinityPojo;
import com.agentforge.backend.modules.gateway.route.SessionAffinityStore;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;

/**
 * 亲和绑定的 MySQL 扩展实现：进程内 L1 + af_route_affinity 持久化。
 *
 * <p>L1 承担每个请求的读写，DB 只在首次绑定、启动预热、按节流续期和失败删除时访问，
 * 避免把热路径变成逐请求 UPDATE。
 */
@Primary
@Component
public class MySqlSessionAffinityStore implements SessionAffinityStore {
    private static final Logger LOGGER = LoggerFactory.getLogger(MySqlSessionAffinityStore.class);

    private static final int LOAD_LIMIT = 100_000;
    private static final long PERSIST_INTERVAL_MS = 60_000L;
    private static final long CLEANUP_INTERVAL_SECONDS = 300L;
    private static final int CLEANUP_BATCH = 1_000;

    private final ConcurrentHashMap<String, Entry> l1 =
            new ConcurrentHashMap<String, Entry>();

    @Resource
    private RouteAffinityDao dao;

    private static final class Entry {
        private final Long channelId;
        private volatile long expireAt;
        private volatile long lastPersistAt;

        private Entry(Long channelId, long expireAt, long lastPersistAt) {
            this.channelId = channelId;
            this.expireAt = expireAt;
            this.lastPersistAt = lastPersistAt;
        }
    }

    @PostConstruct
    public void init() {
        warmUp();
        startCleanup();
    }

    @Override
    public Long get(String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        long now = System.currentTimeMillis();
        Entry entry = l1.get(key);
        if (entry != null) {
            if (entry.expireAt > now) {
                return entry.channelId;
            }
            l1.remove(key, entry);
        }
        try {
            RouteAffinityPojo pojo = dao.selectByKey(key);
            if (pojo == null) {
                return null;
            }
            l1.put(
                    key,
                    new Entry(
                            pojo.getChannelId(),
                            pojo.getExpireAt().getTime(),
                            System.currentTimeMillis()));
            return pojo.getChannelId();
        } catch (Exception e) {
            LOGGER.warn("route.affinity.load_failed key={}", key, e);
            return null;
        }
    }

    @Override
    public void bindIfAbsent(String key, Long channelId, long ttlMs) {
        if (key == null || key.isEmpty() || channelId == null || ttlMs <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        Entry entry =
                l1.compute(
                        key,
                        (k, old) ->
                                old == null || old.expireAt <= now
                                        ? new Entry(channelId, now + ttlMs, now)
                                        : old);
        if (!channelId.equals(entry.channelId)) {
            return;
        }
        try {
            RouteAffinityPojo pojo = new RouteAffinityPojo();
            pojo.setAffinityKey(key);
            pojo.setChannelId(channelId);
            pojo.setExpireAt(new Date(entry.expireAt));
            dao.upsert(pojo);
        } catch (Exception e) {
            LOGGER.warn("route.affinity.persist_failed key={}", key, e);
        }
    }

    @Override
    public void touch(String key, long ttlMs) {
        if (key == null || key.isEmpty() || ttlMs <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        Entry entry = l1.get(key);
        if (entry == null) {
            return;
        }
        entry.expireAt = now + ttlMs;
        if (now - entry.lastPersistAt < PERSIST_INTERVAL_MS) {
            return;
        }
        entry.lastPersistAt = now;
        try {
            int updated = dao.touch(key, entry.channelId, new Date(entry.expireAt));
            if (updated == 0) {
                l1.remove(key, entry);
            }
        } catch (Exception e) {
            LOGGER.warn("route.affinity.touch_failed key={}", key, e);
        }
    }

    @Override
    public boolean removeIfBound(String key, Long channelId) {
        if (key == null || key.isEmpty() || channelId == null) {
            return false;
        }
        Entry entry = l1.get(key);
        boolean removed =
                entry != null && channelId.equals(entry.channelId) && l1.remove(key, entry);
        try {
            dao.deleteIfBound(key, channelId);
        } catch (Exception e) {
            LOGGER.warn("route.affinity.remove_failed key={}", key, e);
        }
        return removed;
    }

    @Override
    public void remove(String key) {
        if (key == null || key.isEmpty()) {
            return;
        }
        l1.remove(key);
        try {
            dao.deleteByKey(key);
        } catch (Exception e) {
            LOGGER.warn("route.affinity.delete_failed key={}", key, e);
        }
    }

    private void warmUp() {
        try {
            for (RouteAffinityPojo pojo : dao.selectAlive(LOAD_LIMIT)) {
                l1.put(
                        pojo.getAffinityKey(),
                        new Entry(
                                pojo.getChannelId(),
                                pojo.getExpireAt().getTime(),
                                System.currentTimeMillis()));
            }
        } catch (Exception e) {
            LOGGER.warn("route.affinity.warmup_failed", e);
        }
    }

    private void startCleanup() {
        ScheduledExecutorService cleanup =
                Executors.newSingleThreadScheduledExecutor(
                        r -> {
                            Thread t = new Thread(r, "route-affinity-cleanup");
                            t.setDaemon(true);
                            return t;
                        });
        cleanup.scheduleWithFixedDelay(
                () -> {
                    try {
                        int affected;
                        do {
                            affected = dao.deleteExpired(CLEANUP_BATCH);
                        } while (affected >= CLEANUP_BATCH);
                    } catch (Exception e) {
                        LOGGER.warn("route.affinity.cleanup_failed", e);
                    }
                },
                CLEANUP_INTERVAL_SECONDS,
                CLEANUP_INTERVAL_SECONDS,
                TimeUnit.SECONDS);
    }
}
