package com.iminling.common.exception;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * 精简异常堆栈：每层异常首帧必留；命中 include 前缀的帧保留，否则命中 exclude 前缀的帧丢弃，其余保留；递归处理 cause 链。
 */
public final class StackTraceFilter {
    /** 常见运行时与框架调用帧。 */
    public static final List<String> DEFAULT_EXCLUDES =
            List.of(
                    "java.lang.reflect.",
                    "java.lang.Thread.",
                    "jdk.internal.",
                    "sun.",
                    "com.sun.",
                    "jakarta.servlet.",
                    "org.springframework.",
                    "org.apache.catalina.",
                    "org.apache.coyote.",
                    "org.apache.tomcat.",
                    "org.eclipse.jetty.",
                    "io.undertow.",
                    "org.apache.ibatis.",
                    "org.mybatis.",
                    "com.baomidou.",
                    "feign.",
                    "okhttp3.",
                    "org.junit.");

    private final List<String> includes;
    private final List<String> excludes;
    private final int maxFrames;

    /**
     * @param maxFrames 每层异常最多输出的帧数，小于等于 0 表示不限制
     */
    public StackTraceFilter(List<String> includes, List<String> excludes, int maxFrames) {
        this.includes = List.copyOf(includes);
        this.excludes = List.copyOf(excludes);
        this.maxFrames = maxFrames;
    }

    public static StackTraceFilter defaults(List<String> includes) {
        return new StackTraceFilter(includes, DEFAULT_EXCLUDES, 0);
    }

    /** 判断第 index 帧（从 0 开始）是否保留，不考虑帧数上限。 */
    public boolean keep(int index, String className) {
        if (index == 0 || matches(includes, className)) return true;
        return !matches(excludes, className);
    }

    public int getMaxFrames() {
        return maxFrames;
    }

    /** 按 printStackTrace 的格式输出精简后的堆栈，被略去的帧以计数代替。 */
    public String render(Throwable error) {
        StringBuilder out = new StringBuilder();
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        String prefix = "";
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (!seen.add(current)) {
                out.append("[CIRCULAR REFERENCE: ").append(current).append("]\n");
                break;
            }
            out.append(prefix).append(current).append('\n');
            appendFrames(out, current.getStackTrace());
            prefix = "Caused by: ";
        }
        return out.toString();
    }

    private void appendFrames(StringBuilder out, StackTraceElement[] frames) {
        List<StackTraceElement> kept = new ArrayList<>();
        for (int i = 0; i < frames.length; i++)
            if (keep(i, frames[i].getClassName())
                    && (maxFrames <= 0 || kept.size() < maxFrames)) kept.add(frames[i]);
        kept.forEach(frame -> out.append("\tat ").append(frame).append('\n'));
        int omitted = frames.length - kept.size();
        if (omitted > 0) out.append("\t... ").append(omitted).append(" frames omitted\n");
    }

    private static boolean matches(List<String> prefixes, String className) {
        for (String prefix : prefixes) if (className.startsWith(prefix)) return true;
        return false;
    }
}
