package com.iminling.redis.lock;

import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** 编程式加锁执行，获取失败抛出 {@link LockAcquireException}。 */
public class LockTemplate {
    private final LockClient client;

    public LockTemplate(LockClient client) {
        this.client = client;
    }

    public <T> T execute(
            String key, long waitTime, long leaseTime, TimeUnit unit, Supplier<T> action) {
        try (var handle = acquire(key, waitTime, leaseTime, unit)) {
            return action.get();
        }
    }

    private LockClient.LockHandle acquire(String key, long waitTime, long leaseTime, TimeUnit unit) {
        try {
            var handle = client.tryLock(key, waitTime, leaseTime, unit);
            if (handle == null) throw new LockAcquireException(key);
            return handle;
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new LockAcquireException(key, error);
        }
    }
}
