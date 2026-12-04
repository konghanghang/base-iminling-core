package com.iminling.core.context;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** 当前线程的传播上下文，值均为字符串。 */
public final class ContextHolder {
    private static final ThreadLocal<Map<String, String>> CONTEXT = new ThreadLocal<>();

    private ContextHolder() {}

    public static String get(String key) {
        Map<String, String> values = CONTEXT.get();
        return values == null ? null : values.get(key);
    }

    /** 返回当前上下文的只读副本。 */
    public static Map<String, String> getAll() {
        Map<String, String> values = CONTEXT.get();
        return values == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    public static void put(String key, String value) {
        Map<String, String> values = CONTEXT.get();
        if (values == null) {
            values = new LinkedHashMap<>();
            CONTEXT.set(values);
        }
        if (value == null) values.remove(key);
        else values.put(key, value);
    }

    /** 以给定内容替换当前上下文，空内容等同于清理。 */
    public static void setAll(Map<String, String> values) {
        if (values == null || values.isEmpty()) CONTEXT.remove();
        else CONTEXT.set(new LinkedHashMap<>(values));
    }

    public static void clear() {
        CONTEXT.remove();
    }
}
