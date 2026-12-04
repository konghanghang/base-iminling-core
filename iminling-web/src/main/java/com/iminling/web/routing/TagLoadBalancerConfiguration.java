package com.iminling.web.routing;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.cloud.loadbalancer.core.ServiceInstanceListSupplier;
import org.springframework.context.annotation.Bean;

/** 在每个服务的 LoadBalancer 子容器中生效，包装已有的实例列表，保留业务原有的选择配置。 */
class TagLoadBalancerConfiguration {
    @Bean
    static BeanPostProcessor tagSupplierPostProcessor(
            ObjectProvider<TagRoutingProperties> properties) {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                return bean instanceof ServiceInstanceListSupplier supplier
                        ? new TagServiceInstanceListSupplier(supplier, properties.getObject())
                        : bean;
            }
        };
    }
}
