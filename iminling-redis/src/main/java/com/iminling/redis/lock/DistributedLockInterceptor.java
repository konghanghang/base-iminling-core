package com.iminling.redis.lock;

import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.expression.Expression;
import org.springframework.expression.spel.standard.SpelExpressionParser;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 处理 {@link DistributedLock} 注解。 */
public class DistributedLockInterceptor implements MethodInterceptor {
    private static final String PREFIX = "lock:";

    private final LockClient client;
    private final LockFailureHandler failureHandler;
    private final SpelExpressionParser parser = new SpelExpressionParser();
    private final ParameterNameDiscoverer names = new DefaultParameterNameDiscoverer();
    private final Map<String, Expression> expressions = new ConcurrentHashMap<>();

    public DistributedLockInterceptor(LockClient client, LockFailureHandler failureHandler) {
        this.client = client;
        this.failureHandler = failureHandler;
    }

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        Method method = targetMethod(invocation);
        DistributedLock lock = AnnotatedElementUtils.findMergedAnnotation(method, DistributedLock.class);
        if (lock == null) return invocation.proceed();
        String key = key(lock, method, invocation.getArguments());
        LockClient.LockHandle handle;
        try {
            handle = client.tryLock(key, lock.waitTime(), lock.leaseTime(), lock.timeUnit());
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new LockAcquireException(key, error);
        }
        if (handle == null) return failureHandler.onFailure(key, invocation);
        try (handle) {
            return invocation.proceed();
        }
    }

    private Method targetMethod(MethodInvocation invocation) {
        Object target = invocation.getThis();
        return target == null
                ? invocation.getMethod()
                : AopUtils.getMostSpecificMethod(invocation.getMethod(), AopUtils.getTargetClass(target));
    }

    private String key(DistributedLock lock, Method method, Object[] arguments) {
        String name =
                lock.name().isEmpty()
                        ? method.getDeclaringClass().getName() + "." + method.getName()
                        : lock.name();
        if (lock.key().isEmpty()) return PREFIX + name;
        var context = new MethodBasedEvaluationContext(null, method, arguments, names);
        Object value = expressions.computeIfAbsent(lock.key(), parser::parseExpression).getValue(context);
        if (value == null)
            throw new IllegalStateException("分布式锁 key 表达式结果为 null: " + lock.key());
        return PREFIX + name + ":" + value;
    }
}
