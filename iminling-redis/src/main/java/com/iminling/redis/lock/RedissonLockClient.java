package com.iminling.redis.lock;

import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.util.concurrent.TimeUnit;

/** 基于 Redisson 可重入锁的实现。 */
public class RedissonLockClient implements LockClient {
    private final RedissonClient redisson;

    public RedissonLockClient(RedissonClient redisson) {
        this.redisson = redisson;
    }

    @Override
    public LockHandle tryLock(String key, long waitTime, long leaseTime, TimeUnit unit)
            throws InterruptedException {
        RLock lock = redisson.getLock(key);
        if (!lock.tryLock(waitTime, leaseTime, unit)) return null;
        return () -> {
            if (lock.isHeldByCurrentThread()) lock.unlock();
        };
    }
}
