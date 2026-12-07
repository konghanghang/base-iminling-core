package com.iminling.web.trace;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

/** 未配置 logging.pattern.correlation 时，让 Spring Boot 默认日志格式输出 traceId。 */
public class TraceLogPatternPostProcessor implements EnvironmentPostProcessor {
    static final String PROPERTY = "logging.pattern.correlation";
    static final String PATTERN = "[%X{" + TraceIds.MDC_KEY + ":-}] ";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!environment.getProperty("app.trace.enabled", Boolean.class, true)) return;
        if (environment.containsProperty(PROPERTY)) return;
        environment.getPropertySources()
                .addLast(new MapPropertySource("iminlingTraceLogPattern", Map.of(PROPERTY, PATTERN)));
    }
}
