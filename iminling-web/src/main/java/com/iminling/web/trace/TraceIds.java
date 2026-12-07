package com.iminling.web.trace;

import com.iminling.web.context.ContextHolder;

import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

/** traceId 的生成、校验与 W3C traceparent 解析。 */
public final class TraceIds {
    /** 服务间传递 traceId 的请求头，也是 ContextHolder 中的键。 */
    public static final String HEADER = "X-Trace-Id";
    /** 日志 MDC 中的键。 */
    public static final String MDC_KEY = "traceId";

    // 限制字符和长度，避免外部传入的值污染日志
    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9._-]{1,64}");
    private static final Pattern TRACEPARENT =
            Pattern.compile("[0-9a-f]{2}-([0-9a-f]{32})-[0-9a-f]{16}-[0-9a-f]{2}");

    private TraceIds() {}

    /** 生成 32 位十六进制 traceId，与 W3C trace-id 格式一致。 */
    public static String newId() {
        var random = ThreadLocalRandom.current();
        return String.format("%016x%016x", random.nextLong(), random.nextLong());
    }

    /** 包装任务：执行时使用新的 traceId，结束后清理，用于定时任务等没有上游的入口。 */
    public static Runnable withNewTrace(Runnable task) {
        return () -> {
            ContextHolder.setAll(java.util.Map.of(HEADER, newId()));
            try {
                task.run();
            } finally {
                ContextHolder.clear();
            }
        };
    }

    public static boolean isValid(String value) {
        return value != null && VALID.matcher(value).matches();
    }

    /** 从 traceparent 中取出 trace-id，格式不正确或全为 0 时返回 null。 */
    public static String fromTraceparent(String value) {
        if (value == null) return null;
        var matcher = TRACEPARENT.matcher(value.trim());
        if (!matcher.matches()) return null;
        String id = matcher.group(1);
        return id.chars().allMatch(c -> c == '0') ? null : id;
    }
}
