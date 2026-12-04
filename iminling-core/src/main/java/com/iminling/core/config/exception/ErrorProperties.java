package com.iminling.core.config.exception;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Web 异常处理配置。 */
@Getter
@Setter
@ConfigurationProperties("app.error")
public class ErrorProperties {
    private Notice notice = new Notice();
    private Debug debug = new Debug();

    @Getter
    @Setter
    public static class Notice {
        /** 未处理异常是否发送错误通知。 */
        private boolean web;
    }

    /** 请求携带正确令牌时在响应中返回异常详情；令牌为空时不生效。 */
    @Getter
    @Setter
    public static class Debug {
        private boolean enabled;
        private String header = "X-Debug-Token";
        private String token;
    }
}
