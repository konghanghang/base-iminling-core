package com.iminling.core.context;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** 将当前上下文写入 OkHttp 出站请求；调用方已显式设置的同名头不覆盖。 */
public class ContextPropagationInterceptor implements Interceptor {
    private final List<ContextPropagator> propagators;

    public ContextPropagationInterceptor(List<ContextPropagator> propagators) {
        this.propagators = List.copyOf(propagators);
    }

    @Override
    public Response intercept(Chain chain) throws IOException {
        Map<String, String> context = ContextHolder.getAll();
        if (context.isEmpty()) return chain.proceed(chain.request());
        Request request = chain.request();
        Request.Builder builder = request.newBuilder();
        propagators.forEach(
                propagator ->
                        propagator.inject(
                                context,
                                (name, value) -> {
                                    if (request.header(name) == null && isVisibleAscii(value))
                                        builder.header(name, value);
                                }));
        return chain.proceed(builder.build());
    }

    // OkHttp 拒绝控制字符与非 ASCII 头部值，这类值不透传以免整次调用失败
    private static boolean isVisibleAscii(String value) {
        return value.chars().allMatch(c -> c == '\t' || (c >= 0x20 && c < 0x7f));
    }
}
