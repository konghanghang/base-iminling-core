package com.iminling.web.log;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/** Servlet 请求日志配置。 */
@Getter
@Setter
@ConfigurationProperties("app.log.request")
public class RequestLogProperties {
    /** 默认排除的 Ant 路径，同时作为业务拦截器排除路径的默认值。 */
    public static final List<String> DEFAULT_EXCLUDE_PATHS =
            List.of(
                    "/error",
                    "/do_not_delete/*",
                    "/fonts/**",
                    "/css/**",
                    "/actuator/**",
                    "/webjars/**");

    /** 默认排除的静态资源后缀。 */
    public static final List<String> DEFAULT_EXCLUDE_SUFFIXES =
            List.of(".js", ".gif", ".jpg", ".jpeg", ".ico", ".css", ".ttd", ".png");

    private boolean enabled = true;
    private List<String> excludePaths = DEFAULT_EXCLUDE_PATHS;
    private List<String> excludeSuffixes = DEFAULT_EXCLUDE_SUFFIXES;
    private List<String> methods = List.of("GET", "POST", "PUT", "DELETE");
    private List<String> ignoreHeaders =
            List.of(
                    "User-Agent",
                    "Cookie",
                    "Accept",
                    "Sec-Fetch-Dest",
                    "Accept-Language",
                    "Cache-Control",
                    "Sec-Fetch-Mode",
                    "Connection",
                    "Accept-Encoding",
                    "Upgrade-Insecure-Requests",
                    "Sec-Fetch-Site",
                    "Sec-Fetch-User");
    /** 输出时以掩码替换值的请求/响应头，不区分大小写；配置后替换默认值。 */
    private List<String> maskHeaders = List.of("Authorization");
    /** 响应日志中请求体与响应体各自保留的最大字符数。 */
    private int maxBodyLength = 2000;
}
