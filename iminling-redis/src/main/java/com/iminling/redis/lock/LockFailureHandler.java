package com.iminling.redis.lock;

import org.aopalliance.intercept.MethodInvocation;

/** {@link DistributedLock} 获取失败时的处理，返回值作为方法结果。 */
@FunctionalInterface
public interface LockFailureHandler {
    Object onFailure(String key, MethodInvocation invocation) throws Throwable;
}
