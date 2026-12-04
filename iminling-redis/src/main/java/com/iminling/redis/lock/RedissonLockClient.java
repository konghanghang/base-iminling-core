package com.iminling.redis.lock;

import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.TimeUnit;

/** 基于 Redisson 可重入锁的实现。 */
public class RedissonLockClient implements LockClient {
    private static final Logger LOG = LoggerFactory.getLogger(RedissonLockClient.class);
    private final RedissonClient redisson;

    public RedissonLockClient(RedissonClient redisson) {
        this.redisson = redisson;
    }

    @Override
    public LockHandle tryLock(String key, long waitTime, long leaseTime, TimeUnit unit)
            throws InterruptedException {
        RLock lock = redisson.getLock(key);
        if (!lock.tryLock(waitTime, leaseTime, unit)) return null;
        return () -> release(key, lock);
    }

    // 方法已执行完成，释放失败（如锁已过期或 Redis 不可用）只记录日志，不改变方法结果
    private static void release(String key, RLock lock) {
        try {
            if (lock.isHeldByCurrentThread()) lock.unlock();
        } catch (RuntimeException error) {
            LOG.warn("释放分布式锁失败: {}", key, error);
        }
    }
}
