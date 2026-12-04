package com.iminling.core.context;

import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** 上下文与请求头之间的转换扩展点，业务可注册多个实现。 */
public interface ContextPropagator {
    /** 从入站请求头读取上下文写入 target。 */
    void extract(Function<String, String> headers, Map<String, String> target);

    /** 将上下文写入出站请求头。 */
    void inject(Map<String, String> context, BiConsumer<String, String> headers);
}
