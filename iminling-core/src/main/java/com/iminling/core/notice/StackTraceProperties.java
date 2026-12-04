package com.iminling.core.notice;

import com.iminling.common.exception.StackTraceFilter;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** 错误通知中的堆栈精简配置。 */
@Getter
@Setter
@ConfigurationProperties("app.stack-trace.simplify")
public class StackTraceProperties {
    private boolean enabled;
    /** 始终保留的类名前缀，通常为业务包名。 */
    private List<String> include = new ArrayList<>();
    /** 丢弃的类名前缀。 */
    private List<String> exclude = new ArrayList<>(StackTraceFilter.DEFAULT_EXCLUDES);
    /** 每层异常最多输出的帧数，0 表示不限制。 */
    private int maxFrames;

    /** 返回通知使用的堆栈渲染方式，未启用时输出完整堆栈。 */
    public Function<Throwable, String> renderer() {
        if (enabled) return new StackTraceFilter(include, exclude, maxFrames)::render;
        return error -> {
            StringWriter stack = new StringWriter();
            error.printStackTrace(new PrintWriter(stack));
            return stack.toString();
        };
    }
}
