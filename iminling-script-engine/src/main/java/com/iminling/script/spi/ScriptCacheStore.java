package com.iminling.script.spi;

import java.time.Duration;

/** 脚本缓存存储，key 已包含扩展点和绑定范围。 */
public interface ScriptCacheStore {
    String get(String key);

    void put(String key, String value, Duration ttl);

    void remove(String key);
}
