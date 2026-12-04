package com.iminling.web.routing;

import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.Request;
import org.springframework.cloud.client.loadbalancer.RequestDataContext;
import org.springframework.cloud.loadbalancer.core.DelegatingServiceInstanceListSupplier;
import org.springframework.cloud.loadbalancer.core.ServiceInstanceListSupplier;
import org.springframework.util.StringUtils;

import reactor.core.publisher.Flux;

import java.util.List;

/** 按请求标签筛选实例：优先同标签实例，其次正式实例，不使用其他标签的实例。 */
public class TagServiceInstanceListSupplier extends DelegatingServiceInstanceListSupplier {
    private final TagRoutingProperties properties;

    public TagServiceInstanceListSupplier(
            ServiceInstanceListSupplier delegate, TagRoutingProperties properties) {
        super(delegate);
        this.properties = properties;
    }

    @Override
    public Flux<List<ServiceInstance>> get() {
        return delegate.get().map(instances -> select(instances, null));
    }

    @Override
    @SuppressWarnings("rawtypes")
    public Flux<List<ServiceInstance>> get(Request request) {
        String tag = requestTag(request);
        return delegate.get(request).map(instances -> select(instances, tag));
    }

    private String requestTag(Request<?> request) {
        return request.getContext() instanceof RequestDataContext context
                        && context.getClientRequest() != null
                ? context.getClientRequest().getHeaders().getFirst(properties.getHeader())
                : null;
    }

    private List<ServiceInstance> select(List<ServiceInstance> instances, String tag) {
        if (StringUtils.hasText(tag)) {
            List<ServiceInstance> tagged =
                    instances.stream().filter(instance -> tag.equals(tag(instance))).toList();
            if (!tagged.isEmpty()) return tagged;
        }
        return instances.stream().filter(instance -> !StringUtils.hasText(tag(instance))).toList();
    }

    private String tag(ServiceInstance instance) {
        return instance.getMetadata() == null
                ? null
                : instance.getMetadata().get(properties.getMetadataKey());
    }
}
