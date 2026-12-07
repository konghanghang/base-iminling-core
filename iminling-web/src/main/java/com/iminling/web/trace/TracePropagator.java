package com.iminling.web.trace;

import com.iminling.web.context.ContextPropagator;

import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * 读取并传递 traceId：优先取 X-Trace-Id，其次取 traceparent 中的 trace-id，都没有时生成新的。
 *
 * <p>入站请求、消息消费等读取上下文的入口因此总会得到 traceId。
 */
public class TracePropagator implements ContextPropagator {
    @Override
    public void extract(Function<String, String> headers, Map<String, String> target) {
        String id = headers.apply(TraceIds.HEADER);
        if (!TraceIds.isValid(id)) id = TraceIds.fromTraceparent(headers.apply("traceparent"));
        target.put(TraceIds.HEADER, id == null ? TraceIds.newId() : id);
    }

    @Override
    public void inject(Map<String, String> context, BiConsumer<String, String> headers) {
        String id = context.get(TraceIds.HEADER);
        if (id != null) headers.accept(TraceIds.HEADER, id);
    }
}
