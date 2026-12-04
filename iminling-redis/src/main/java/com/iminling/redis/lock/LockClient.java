package com.iminling.redis.lock;

import java.util.concurrent.TimeUnit;

/** 分布式锁实现的扩展点。 */
public interface LockClient {
    /**
     * @return 获取成功时返回句柄，失败返回 null
     */
    LockHandle tryLock(String key, long waitTime, long leaseTime, TimeUnit unit)
            throws InterruptedException;

    /** 已获取的锁，close 时释放；只释放当前线程持有的锁。 */
    interface LockHandle extends AutoCloseable {
        @Override
        void close();
    }
}
