package com.iminling.core.context;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.task.TaskDecorator;

import java.util.List;

/** 跨服务上下文传播，需显式开启 app.context.enabled。 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "app.context", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(ContextProperties.class)
public class ContextAutoConfiguration {
    @Bean
    public HeaderContextPropagator headerContextPropagator(ContextProperties properties) {
        return new HeaderContextPropagator(properties.getHeaders());
    }

    @Bean
    @ConditionalOnMissingBean
    public ContextFilter contextFilter(
            ObjectProvider<ContextPropagator> propagators, ContextProperties properties) {
        return new ContextFilter(propagators.orderedStream().toList(), properties.isMdc());
    }

    @Bean
    @ConditionalOnMissingBean
    public ContextPropagationInterceptor contextPropagationInterceptor(
            ObjectProvider<ContextPropagator> propagators) {
        return new ContextPropagationInterceptor(propagators.orderedStream().toList());
    }

    @Bean
    @ConditionalOnMissingBean(TaskDecorator.class)
    @ConditionalOnProperty(prefix = "app.context", name = "async", havingValue = "true")
    public TaskDecorator contextTaskDecorator() {
        return task -> ContextSnapshot.capture().wrap(task);
    }
}
