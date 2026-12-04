package com.iminling.web.internal;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 服务间内部调用标记配置。 */
@Getter
@Setter
@ConfigurationProperties("app.internal-call")
public class InternalCallProperties {
    public static final String DEFAULT_HEADER = "X-Internal-Call";

    /** 默认 RestTemplate 与 Feign Client 的出站请求是否携带标记。 */
    private boolean enabled = true;
    /** 标记请求头名称，调用方与服务端需要一致。 */
    private String header = DEFAULT_HEADER;
}
