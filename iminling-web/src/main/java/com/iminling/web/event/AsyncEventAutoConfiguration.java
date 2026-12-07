package com.iminling.web.event;

import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 异步事件监听，只作用于标注了 {@link AsyncEventListener} 的方法。 */
@AutoConfiguration
@EnableConfigurationProperties(AsyncEventProperties.class)
public class AsyncEventAutoConfiguration {
    @Bean
    public EventPools eventPools(AsyncEventProperties properties) {
        return new EventPools(properties);
    }

    @Bean
    public static AsyncEventListenerFactory asyncEventListenerFactory(ObjectProvider<EventPools> pools) {
        return new AsyncEventListenerFactory(pools);
    }

    /** 存在 Micrometer 时上报每个线程池的活跃线程数、排队数和拒绝次数。 */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(MeterRegistry.class)
    static class Metrics {
        @Bean
        public MeterBinder eventPoolMetrics(EventPools pools) {
            return registry -> {
                for (EventPools.Pool pool : pools.all()) {
                    Gauge.builder("app.event.pool.active", pool, EventPools.Pool::activeCount)
                            .tag("pool", pool.name())
                            .register(registry);
                    Gauge.builder("app.event.pool.queued", pool, EventPools.Pool::queueSize)
                            .tag("pool", pool.name())
                            .register(registry);
                    FunctionCounter.builder("app.event.pool.rejected", pool, EventPools.Pool::rejectedCount)
                            .tag("pool", pool.name())
                            .register(registry);
                }
            };
        }
    }
}
