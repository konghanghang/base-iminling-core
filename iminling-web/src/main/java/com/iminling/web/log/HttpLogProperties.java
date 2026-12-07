package com.iminling.web.log;

import com.iminling.common.http.OkHttpLoggingInterceptor;

import lombok.Getter;
import lombok.Setter;

import okhttp3.OkHttpClient;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/** 默认 RestTemplate 与 Feign Client 的出站请求日志配置。 */
@Getter
@Setter
@ConfigurationProperties("app.log.http")
public class HttpLogProperties {
    private boolean enabled = true;
    /** 请求体、响应体各自保留的最大字符数；HttpLog.full 中的调用不截断。 */
    private int maxBodyLength = OkHttpLoggingInterceptor.DEFAULT_MAX_BODY_LENGTH;
    /** 以掩码输出的头，不区分大小写；配置后替换默认值。 */
    private List<String> maskHeaders = List.of("Authorization");

    /** 按配置调整客户端中的日志拦截器，关闭时移除。 */
    public void apply(OkHttpClient.Builder builder) {
        if (!enabled) {
            builder.interceptors().removeIf(OkHttpLoggingInterceptor.class::isInstance);
            return;
        }
        builder.interceptors().stream()
                .filter(OkHttpLoggingInterceptor.class::isInstance)
                .map(OkHttpLoggingInterceptor.class::cast)
                .forEach(
                        interceptor -> {
                            interceptor.setMaxBodyLength(maxBodyLength);
                            interceptor.setMaskHeaders(maskHeaders);
                        });
    }
}
