package com.iminling.script.api;

import java.util.*;

/** 一次调用所属的业务范围，维度名称与 {@link ExtensionPoint#scopes()} 对应。 */
public final class Scope {
    private static final Scope EMPTY = new Scope(Map.of());
    private final Map<String, String> values;

    private Scope(Map<String, String> values) {
        this.values = values;
    }

    public static Scope empty() {
        return EMPTY;
    }

    public static Scope of(String dimension, Object value) {
        return EMPTY.and(dimension, value);
    }

    /** 返回增加一个维度后的新对象，value 为 null 时忽略。 */
    public Scope and(String dimension, Object value) {
        if (value == null) return this;
        Map<String, String> copy = new LinkedHashMap<>(values);
        copy.put(dimension, String.valueOf(value));
        return new Scope(Collections.unmodifiableMap(copy));
    }

    public Map<String, String> asMap() {
        return values;
    }
}
