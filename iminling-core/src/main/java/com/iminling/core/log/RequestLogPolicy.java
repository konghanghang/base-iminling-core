package com.iminling.core.log;

import com.iminling.core.util.PathMatcher;

import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** 由 {@link RequestLogProperties} 构建的请求日志判定规则。 */
public class RequestLogPolicy {
    private static final String MASK = "******";

    private final boolean enabled;
    private final PathMatcher excludes;
    private final Set<String> methods;
    private final Set<String> ignoreHeaders;
    private final Set<String> maskHeaders;
    private final int maxBodyLength;

    /**
     * @param extraMaskHeaders 除配置外额外需要脱敏的头，例如调试令牌头
     */
    public RequestLogPolicy(RequestLogProperties properties, Collection<String> extraMaskHeaders) {
        if (properties.getMaxBodyLength() < 0)
            throw new IllegalArgumentException("app.log.request.max-body-length 不能小于 0");
        enabled = properties.isEnabled();
        excludes =
                new PathMatcher(
                        Set.copyOf(properties.getExcludePaths()),
                        Set.copyOf(properties.getExcludeSuffixes()));
        methods = upper(properties.getMethods());
        ignoreHeaders = lower(properties.getIgnoreHeaders());
        maskHeaders = new HashSet<>(lower(properties.getMaskHeaders()));
        maskHeaders.addAll(lower(extraMaskHeaders));
        maxBodyLength = properties.getMaxBodyLength();
    }

    public boolean shouldLog(String method, String uri) {
        return enabled && methods.contains(method.toUpperCase(Locale.ROOT)) && !excludes.match(uri);
    }

    public boolean isIgnoredHeader(String name) {
        return ignoreHeaders.contains(name.toLowerCase(Locale.ROOT));
    }

    /** 返回输出用的头部值，需脱敏的头部以掩码替换。 */
    public String headerValue(String name, String value) {
        return value != null && maskHeaders.contains(name.toLowerCase(Locale.ROOT)) ? MASK : value;
    }

    public String truncate(String body) {
        return body.substring(0, Math.min(maxBodyLength, body.length()));
    }

    private static Set<String> upper(Collection<String> values) {
        return values.stream().map(v -> v.toUpperCase(Locale.ROOT)).collect(Collectors.toSet());
    }

    private static Set<String> lower(Collection<String> values) {
        return values.stream().map(v -> v.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
    }
}
