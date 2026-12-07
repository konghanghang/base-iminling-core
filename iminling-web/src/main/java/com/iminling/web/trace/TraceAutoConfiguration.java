package com.iminling.web.trace;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/** 默认开启的 traceId，设置 app.trace.enabled=false 关闭。 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "app.trace", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TraceAutoConfiguration {
    @Bean
    public TracePropagator tracePropagator() {
        return new TracePropagator();
    }
}
