package com.iminling.web.routing;

import com.iminling.web.context.HeaderContextPropagator;

import feign.Feign;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.client.serviceregistry.Registration;
import org.springframework.cloud.loadbalancer.annotation.LoadBalancerClients;
import org.springframework.cloud.loadbalancer.support.LoadBalancerClientFactory;
import org.springframework.context.annotation.Bean;

import java.util.List;

/** 标签路由，需显式开启 app.tag-routing.enabled。 */
@AutoConfiguration
@ConditionalOnClass({Feign.class, LoadBalancerClientFactory.class})
@ConditionalOnProperty(prefix = "app.tag-routing", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(TagRoutingProperties.class)
@LoadBalancerClients(defaultConfiguration = TagLoadBalancerConfiguration.class)
public class TagRoutingAutoConfiguration {
    /** 自动透传标签请求头，不需要再加入 app.context.headers。 */
    @Bean
    public HeaderContextPropagator tagContextPropagator(
            TagRoutingProperties properties,
            @Value("${app.context.enabled:false}") boolean contextEnabled,
            @Value("${app.trace.enabled:true}") boolean traceEnabled) {
        if (!contextEnabled && !traceEnabled)
            throw new IllegalStateException(
                    "标签路由依赖上下文传播，请设置 app.context.enabled=true 或保持 app.trace.enabled 开启");
        return new HeaderContextPropagator(List.of(properties.getHeader()));
    }

    /** 本实例的标签取自注册信息，没有注册组件时视为正式实例。 */
    @Bean
    public TagRequestInterceptor tagRequestInterceptor(
            TagRoutingProperties properties, ObjectProvider<Registration> registration) {
        return new TagRequestInterceptor(
                properties.getHeader(),
                () -> {
                    Registration self = registration.getIfAvailable();
                    return self == null || self.getMetadata() == null
                            ? null
                            : self.getMetadata().get(properties.getMetadataKey());
                });
    }
}
