package com.iminling.core.config.rest;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** 按目标主机、服务、路径和方法覆盖 HTTP 超时。 */
@Getter
@Setter
@ConfigurationProperties("app.http.timeout")
public class HttpTimeoutProperties {
    private boolean enabled;
    /** 按声明顺序匹配，取第一条命中的规则。 */
    private List<Rule> rules = new ArrayList<>();

    /** 未设置的条件不参与匹配，未设置的超时沿用客户端默认值。 */
    @Getter
    @Setter
    public static class Rule {
        private String host;
        /** Feign 客户端名称，仅对 Feign 请求生效。 */
        private String service;
        /** Ant 风格路径，不区分大小写。 */
        private String path;
        private String method;
        private Duration connect;
        private Duration read;
        /** 仅对 RestTemplate 生效，Feign 没有写超时设置。 */
        private Duration write;
    }
}
