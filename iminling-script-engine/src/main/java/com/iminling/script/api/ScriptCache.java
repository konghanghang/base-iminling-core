package com.iminling.script.api;

import java.time.Duration;

/** 带过期时间的字符串缓存，用于第三方 token 等。 */
public interface ScriptCache {
    /** 不存在或已过期时返回 null。 */
    String get(String key);

    void put(String key, String value, Duration ttl);

    void remove(String key);
}
