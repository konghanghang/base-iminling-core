package com.iminling.redis.lock;

import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.redisson.api.RedissonClient;
import org.springframework.aop.Advisor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Role;
import org.springframework.core.Ordered;

/** 存在 RedissonClient Bean 时启用分布式锁。 */
@AutoConfiguration(
        afterName = {
            "org.redisson.spring.starter.RedissonAutoConfigurationV2",
            "org.redisson.spring.starter.RedissonAutoConfigurationV4"
        })
@ConditionalOnClass(RedissonClient.class)
@ConditionalOnBean(RedissonClient.class)
public class LockAutoConfiguration {
    /** 优先于默认顺序的事务、缓存等切面，保证锁包住事务，提交后才释放。 */
    public static final int ADVISOR_ORDER = Ordered.LOWEST_PRECEDENCE - 1000;
    @Bean
    @ConditionalOnMissingBean
    public LockClient lockClient(RedissonClient redisson) {
        return new RedissonLockClient(redisson);
    }

    @Bean
    @ConditionalOnMissingBean
    public LockTemplate lockTemplate(LockClient client) {
        return new LockTemplate(client);
    }

    @Bean
    @ConditionalOnMissingBean
    public LockFailureHandler lockFailureHandler() {
        return (key, invocation) -> {
            throw new LockAcquireException(key);
        };
    }

    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    public static Advisor distributedLockAdvisor(
            ObjectProvider<LockClient> client,
            ObjectProvider<LockFailureHandler> handler) {
        var advisor =
                new DefaultPointcutAdvisor(
                        new AnnotationMatchingPointcut(null, DistributedLock.class, true),
                        new LazyInterceptor(client, handler));
        advisor.setOrder(ADVISOR_ORDER);
        return advisor;
    }

    // Advisor 需在后置处理器阶段创建，依赖延迟到首次调用时获取
    private static final class LazyInterceptor implements MethodInterceptor {
        private final ObjectProvider<LockClient> client;
        private final ObjectProvider<LockFailureHandler> handler;
        private volatile DistributedLockInterceptor delegate;

        private LazyInterceptor(
                ObjectProvider<LockClient> client,
                ObjectProvider<LockFailureHandler> handler) {
            this.client = client;
            this.handler = handler;
        }

        @Override
        public Object invoke(MethodInvocation invocation) throws Throwable {
            DistributedLockInterceptor current = delegate;
            if (current == null) {
                current = new DistributedLockInterceptor(client.getObject(), handler.getObject());
                delegate = current;
            }
            return current.invoke(invocation);
        }
    }
}
