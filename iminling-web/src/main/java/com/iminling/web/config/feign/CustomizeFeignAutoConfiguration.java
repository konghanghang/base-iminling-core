package com.iminling.web.config.feign;

import com.iminling.common.http.OkHttpUtils;
import com.iminling.web.config.feign.client.CustomizeFeignClient;
import com.iminling.web.config.feign.decode.ResponseDecoder;
import com.iminling.web.config.rest.HttpTimeoutMatcher;
import com.iminling.web.config.rest.HttpTimeoutProperties;
import com.iminling.web.context.ContextPropagationInterceptor;
import com.iminling.web.internal.InternalCallInterceptor;
import com.iminling.web.log.HttpLogProperties;

import feign.Client;
import feign.Feign;
import feign.codec.Decoder;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.autoconfigure.WebMvcRegistrations;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.loadbalancer.support.LoadBalancerClientFactory;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.cloud.openfeign.loadbalancer.*;
import org.springframework.cloud.openfeign.support.*;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@AutoConfiguration(
        beforeName = {
            "org.springframework.cloud.openfeign.FeignAutoConfiguration",
            "org.springframework.cloud.openfeign.loadbalancer.FeignLoadBalancerAutoConfiguration"
        })
@ConditionalOnClass({Feign.class, LoadBalancerClientFactory.class})
@ConditionalOnProperty(
        prefix = "app.customize",
        name = "feign",
        havingValue = "true",
        matchIfMissing = true)
@EnableConfigurationProperties({HttpTimeoutProperties.class, HttpLogProperties.class})
public class CustomizeFeignAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(Client.class)
    public Client feignClient(
            ObjectProvider<LoadBalancerClient> clients,
            ObjectProvider<LoadBalancerClientFactory> factories,
            ObjectProvider<LoadBalancerFeignRequestTransformer> transformers,
            ObjectProvider<HttpTimeoutMatcher> timeoutMatchers,
            HttpTimeoutProperties timeoutProperties,
            ObjectProvider<ContextPropagationInterceptor> contextInterceptor,
            ObjectProvider<InternalCallInterceptor> internalInterceptor,
            HttpLogProperties httpLog) {
        var builder = OkHttpUtils.okHttpClientBuilder().retryOnConnectionFailure(false);
        httpLog.apply(builder);
        contextInterceptor.ifAvailable(interceptor -> builder.interceptors().add(0, interceptor));
        internalInterceptor.ifAvailable(interceptor -> builder.interceptors().add(0, interceptor));
        Client delegate =
                new CustomizeFeignClient(
                        builder.build(),
                        timeoutMatchers.getIfAvailable(
                                () -> new HttpTimeoutMatcher(timeoutProperties)));
        LoadBalancerClient client = clients.getIfAvailable();
        LoadBalancerClientFactory factory = factories.getIfAvailable();
        return client == null || factory == null
                ? delegate
                : new FeignBlockingLoadBalancerClient(
                        delegate, client, factory, transformers.orderedStream().toList());
    }

    @Bean
    @ConditionalOnMissingBean(Decoder.class)
    public Decoder feignDecoder(ObjectProvider<FeignHttpMessageConverters> converters) {
        return new ResponseEntityDecoder(new ResponseDecoder(new SpringDecoder(converters)));
    }

    @Bean
    public WebMvcRegistrations feignWebRegistrations() {
        return new WebMvcRegistrations() {
            @Override
            public RequestMappingHandlerMapping getRequestMappingHandlerMapping() {
                return new RequestMappingHandlerMapping() {
                    @Override
                    protected boolean isHandler(Class<?> type) {
                        return super.isHandler(type)
                                && !AnnotatedElementUtils.hasAnnotation(type, FeignClient.class);
                    }
                };
            }
        };
    }
}
