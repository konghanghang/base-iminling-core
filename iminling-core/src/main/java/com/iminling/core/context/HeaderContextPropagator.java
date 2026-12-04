package com.iminling.core.context;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** 按配置的请求头白名单原样透传。 */
public class HeaderContextPropagator implements ContextPropagator {
    private final List<String> headers;

    public HeaderContextPropagator(List<String> headers) {
        this.headers = List.copyOf(headers);
    }

    @Override
    public void extract(Function<String, String> reader, Map<String, String> target) {
        for (String name : headers) {
            String value = reader.apply(name);
            if (value != null && !value.isEmpty()) target.put(name, value);
        }
    }

    @Override
    public void inject(Map<String, String> context, BiConsumer<String, String> writer) {
        for (String name : headers) {
            String value = context.get(name);
            if (value != null) writer.accept(name, value);
        }
    }
}
