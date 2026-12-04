package com.iminling.redis.lock;

import java.lang.annotation.*;
import java.util.concurrent.TimeUnit;

/**
 * 方法执行前获取分布式锁，执行结束后释放；获取失败交由 {@link LockFailureHandler}，默认抛出 {@link LockAcquireException}。
 *
 * <p>锁 key 为 {@code lock:<name>[:<key>]}。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface DistributedLock {
    /** 锁名称，默认为“类全名.方法名”。 */
    String name() default "";

    /** SpEL，可用 #参数名 引用方法参数；为空时只按 name 加锁，结果为 null 时抛出异常。 */
    String key() default "";

    /** 等待时间，0 表示不等待。 */
    long waitTime() default 0;

    /** 持有时间，-1 表示由看门狗自动续期直至释放。 */
    long leaseTime() default -1;

    TimeUnit timeUnit() default TimeUnit.MILLISECONDS;
}
