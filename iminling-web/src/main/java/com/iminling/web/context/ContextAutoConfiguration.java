package com.iminling.web.context;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.task.TaskDecorator;

import java.util.List;

/** 跨服务上下文传播，开启 app.context.enabled 或 traceId（默认开启）时生效。 */
@AutoConfiguration
@Conditional(ContextAutoConfiguration.Enabled.class)
@EnableConfigurationProperties(ContextProperties.class)
public class ContextAutoConfiguration {
    static class Enabled extends AnyNestedCondition {
        Enabled() {
            super(ConfigurationPhase.REGISTER_BEAN);
        }

        @ConditionalOnProperty(prefix = "app.context", name = "enabled", havingValue = "true")
        static class Context {}

        @ConditionalOnProperty(prefix = "app.trace", name = "enabled", havingValue = "true", matchIfMissing = true)
        static class Trace {}
    }

    @Bean
    public HeaderContextPropagator headerContextPropagator(ContextProperties properties) {
        return new HeaderContextPropagator(properties.getHeaders());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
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
