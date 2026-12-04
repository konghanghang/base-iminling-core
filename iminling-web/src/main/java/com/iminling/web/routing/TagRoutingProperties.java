package com.iminling.web.routing;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 标签路由配置。 */
@Getter
@Setter
@ConfigurationProperties("app.tag-routing")
public class TagRoutingProperties {
    private boolean enabled;
    /** 携带标签的请求头，链路上各服务需要一致。 */
    private String header = "X-Route-Tag";
    /** 实例 metadata 中的标签键，没有该键或值为空的是正式实例。 */
    private String metadataKey = "tag";
}
