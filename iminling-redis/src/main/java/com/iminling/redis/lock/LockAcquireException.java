package com.iminling.redis.lock;

/** 未能在等待时间内获取分布式锁。 */
public class LockAcquireException extends RuntimeException {
    private final String key;

    public LockAcquireException(String key) {
        super("获取分布式锁失败: " + key);
        this.key = key;
    }

    public LockAcquireException(String key, Throwable cause) {
        super("获取分布式锁失败: " + key, cause);
        this.key = key;
    }

    public String getKey() {
        return key;
    }
}
