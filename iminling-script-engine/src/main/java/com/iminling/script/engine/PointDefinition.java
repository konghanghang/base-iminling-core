package com.iminling.script.engine;

import com.iminling.script.api.ExtensionPoint;
import com.iminling.script.api.Scope;

import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 解析并校验后的扩展点声明。 */
final class PointDefinition {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");
    private static final Pattern TIMEOUT = Pattern.compile("(\\d{1,9})(ms|s|m)");
    private final Class<?> type;
    private final ExtensionPoint settings;
    private final Duration timeout;
    private final int maxConcurrency;
    private final int queueCapacity;
    private final int maxPerKey;
    private final SandboxConfiguration compilerConfig;

    PointDefinition(Class<?> type, PointOptions options) {
        this.type = type;
        this.settings = type.getAnnotation(ExtensionPoint.class);
        if (!type.isInterface() || settings == null)
            throw new IllegalArgumentException(type.getName() + " 不是标注 @ExtensionPoint 的接口");
        if (!NAME.matcher(settings.name()).matches())
            throw new IllegalArgumentException("扩展点名称不合法: " + settings.name());
        if (!settings.isolateBy().isEmpty()
                && !Arrays.asList(settings.scopes()).contains(settings.isolateBy()))
            throw new IllegalArgumentException("隔离维度未在 scopes 中声明: " + settings.isolateBy());
        this.timeout =
                options.getTimeout() != null
                        ? options.getTimeout()
                        : parseTimeout(settings.timeout());
        this.maxConcurrency =
                options.getMaxConcurrency() != null
                        ? options.getMaxConcurrency()
                        : settings.maxConcurrency();
        this.queueCapacity =
                options.getQueueCapacity() != null
                        ? options.getQueueCapacity()
                        : settings.queueCapacity();
        this.maxPerKey =
                options.getMaxShare() == 1
                        ? Integer.MAX_VALUE
                        : Math.max(1, (int) (maxConcurrency * options.getMaxShare()));
        this.compilerConfig = new SandboxConfiguration(new SandboxPolicy(type, settings));
    }

    private static Duration parseTimeout(String text) {
        Matcher matcher = TIMEOUT.matcher(text);
        if (!matcher.matches() || Long.parseLong(matcher.group(1)) == 0)
            throw new IllegalArgumentException("扩展点超时格式不合法: " + text);
        long value = Long.parseLong(matcher.group(1));
        return switch (matcher.group(2)) {
            case "ms" -> Duration.ofMillis(value);
            case "s" -> Duration.ofSeconds(value);
            default -> Duration.ofMinutes(value);
        };
    }

    /** 按声明顺序从最具体到最宽泛返回查找范围，缺少对应维度值的层级跳过。 */
    List<Map<String, String>> levels(Scope scope) {
        String[] names = settings.scopes();
        if (names.length == 0) return List.of(Map.of());
        List<Map<String, String>> levels = new ArrayList<>();
        for (int start = 0; start < names.length; start++) {
            List<String> level = Arrays.asList(names).subList(start, names.length);
            if (!scope.asMap().keySet().containsAll(level)) continue;
            Map<String, String> values = new LinkedHashMap<>();
            level.forEach(name -> values.put(name, scope.asMap().get(name)));
            levels.add(Collections.unmodifiableMap(values));
        }
        return levels;
    }

    Class<?> getType() {
        return type;
    }

    String getName() {
        return settings.name();
    }

    ExtensionPoint getSettings() {
        return settings;
    }

    Duration getTimeout() {
        return timeout;
    }

    int getMaxConcurrency() {
        return maxConcurrency;
    }

    int getQueueCapacity() {
        return queueCapacity;
    }

    int getMaxPerKey() {
        return maxPerKey;
    }

    /** 调用所属的隔离维度值，未声明隔离或调用没有该维度时为 null。 */
    String isolationKey(Scope scope) {
        return settings.isolateBy().isEmpty() ? null : scope.asMap().get(settings.isolateBy());
    }

    SandboxConfiguration getCompilerConfig() {
        return compilerConfig;
    }
}
