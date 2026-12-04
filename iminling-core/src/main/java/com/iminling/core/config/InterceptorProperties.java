package com.iminling.core.config;

import com.iminling.core.log.RequestLogProperties;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/** 业务拦截器（参数预读、登录与权限过滤器）的排除路径配置。 */
@Getter
@Setter
@ConfigurationProperties("app.web.interceptor")
public class InterceptorProperties {
    private List<String> excludePaths = RequestLogProperties.DEFAULT_EXCLUDE_PATHS;
    private List<String> excludeSuffixes = RequestLogProperties.DEFAULT_EXCLUDE_SUFFIXES;
}
