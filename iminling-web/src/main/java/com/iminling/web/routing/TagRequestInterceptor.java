package com.iminling.web.routing;

import com.iminling.web.context.ContextHolder;

import feign.RequestInterceptor;
import feign.RequestTemplate;

import java.util.function.Supplier;
import java.util.regex.Pattern;

/** 选择实例前把当前标签写入 Feign 请求，没有标签时使用本实例的标签；方法已声明同名头时不覆盖。 */
public class TagRequestInterceptor implements RequestInterceptor {
    // 限制字符范围，避免被 Feign 当作模板解析或被 OkHttp 拒绝
    private static final Pattern TAG = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private final String header;
    private final Supplier<String> ownTag;

    public TagRequestInterceptor(String header, Supplier<String> ownTag) {
        this.header = header;
        this.ownTag = ownTag;
    }

    @Override
    public void apply(RequestTemplate template) {
        if (template.headers().containsKey(header)) return;
        String tag = ContextHolder.get(header);
        if (tag == null || tag.isEmpty()) tag = ownTag.get();
        if (tag != null && TAG.matcher(tag).matches()) template.header(header, tag);
    }
}
