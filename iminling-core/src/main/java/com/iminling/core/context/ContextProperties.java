package com.iminling.core.context;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/** 跨服务上下文传播配置。 */
@Getter
@Setter
@ConfigurationProperties("app.context")
public class ContextProperties {
    private boolean enabled;
    /** 从入站请求读取并向出站请求透传的请求头。 */
    private List<String> headers = new ArrayList<>();
    /** 将上下文写入 MDC，键为请求头名。 */
    private boolean mdc;
    /** 注册 TaskDecorator，使 Spring 默认异步执行器继承上下文。 */
    private boolean async;
}
