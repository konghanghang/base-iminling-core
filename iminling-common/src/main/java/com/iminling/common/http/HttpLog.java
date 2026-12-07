package com.iminling.common.http;

import java.util.function.Supplier;

/**
 * 控制出站 HTTP 日志的记录方式。
 *
 * <p>默认按长度截断请求体和响应体；在 {@link #full} 中发起的同步调用完整记录，用于客户回调等需要留存原始内容的场景。
 */
public final class HttpLog {
    private static final ThreadLocal<Boolean> FULL = new ThreadLocal<>();

    private HttpLog() {}

    /** 在当前线程中执行 action，其间发起的同步调用完整记录请求体和响应体。 */
    public static <T> T full(Supplier<T> action) {
        Boolean outer = FULL.get();
        FULL.set(Boolean.TRUE);
        try {
            return action.get();
        } finally {
            if (outer == null) FULL.remove();
            else FULL.set(outer);
        }
    }

    public static void full(Runnable action) {
        full(
                () -> {
                    action.run();
                    return null;
                });
    }

    static boolean isFull() {
        return Boolean.TRUE.equals(FULL.get());
    }
}
