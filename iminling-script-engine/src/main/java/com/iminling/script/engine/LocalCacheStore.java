package com.iminling.script.engine;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.iminling.script.spi.ScriptCacheStore;

import java.time.Duration;

/** 进程内缓存，每个条目单独设置过期时间。 */
final class LocalCacheStore implements ScriptCacheStore {
    private final Cache<String, Entry> cache =
            Caffeine.newBuilder()
                    .maximumSize(10_000)
                    .expireAfter(
                            Expiry.<String, Entry>writing((key, entry) -> entry.ttl()))
                    .build();

    @Override
    public String get(String key) {
        Entry entry = cache.getIfPresent(key);
        return entry == null ? null : entry.value();
    }

    @Override
    public void put(String key, String value, Duration ttl) {
        cache.put(key, new Entry(value, ttl));
    }

    @Override
    public void remove(String key) {
        cache.invalidate(key);
    }

    private record Entry(String value, Duration ttl) {}
}
