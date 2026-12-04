package com.iminling.core.config.rest;

import com.iminling.core.config.rest.HttpTimeoutProperties.Rule;

import org.springframework.util.AntPathMatcher;

import java.util.List;
import java.util.Optional;

/** 按 {@link HttpTimeoutProperties} 查找请求命中的超时规则。 */
public class HttpTimeoutMatcher {
    private final List<Rule> rules;
    private final AntPathMatcher matcher = new AntPathMatcher();

    public HttpTimeoutMatcher(HttpTimeoutProperties properties) {
        rules = properties.isEnabled() ? List.copyOf(properties.getRules()) : List.of();
        matcher.setCaseSensitive(false);
    }

    public boolean isEmpty() {
        return rules.isEmpty();
    }

    /** service 为 null 表示非 Feign 请求，声明了 service 的规则不会命中。 */
    public Optional<Rule> match(String host, String service, String method, String path) {
        return rules.stream()
                .filter(
                        rule ->
                                same(rule.getHost(), host)
                                        && same(rule.getService(), service)
                                        && same(rule.getMethod(), method)
                                        && (rule.getPath() == null
                                                || matcher.match(rule.getPath(), path)))
                .findFirst();
    }

    private static boolean same(String expected, String actual) {
        return expected == null || expected.equalsIgnoreCase(actual);
    }
}
