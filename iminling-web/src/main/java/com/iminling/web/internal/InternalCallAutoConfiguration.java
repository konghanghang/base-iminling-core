package com.iminling.web.internal;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/** 注册默认 HTTP 客户端使用的内部调用标记，非 Web 应用同样生效。 */
@AutoConfiguration
@EnableConfigurationProperties(InternalCallProperties.class)
public class InternalCallAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(
            prefix = "app.internal-call",
            name = "enabled",
            havingValue = "true",
            matchIfMissing = true)
    public InternalCallInterceptor internalCallInterceptor(InternalCallProperties properties) {
        return new InternalCallInterceptor(properties.getHeader());
    }
}
