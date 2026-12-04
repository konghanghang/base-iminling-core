package com.iminling.core.context;

import java.util.Map;
import java.util.concurrent.Callable;

/** 在提交异步任务的线程上捕获上下文，并在执行线程中恢复。 */
public final class ContextSnapshot {
    private final Map<String, String> values;

    private ContextSnapshot(Map<String, String> values) {
        this.values = values;
    }

    public static ContextSnapshot capture() {
        return new ContextSnapshot(ContextHolder.getAll());
    }

    // 执行结束后恢复执行线程原有上下文，兼容调用方线程直接执行的情况
    public Runnable wrap(Runnable task) {
        return () -> {
            Map<String, String> previous = ContextHolder.getAll();
            ContextHolder.setAll(values);
            try {
                task.run();
            } finally {
                ContextHolder.setAll(previous);
            }
        };
    }

    public <T> Callable<T> wrap(Callable<T> task) {
        return () -> {
            Map<String, String> previous = ContextHolder.getAll();
            ContextHolder.setAll(values);
            try {
                return task.call();
            } finally {
                ContextHolder.setAll(previous);
            }
        };
    }
}
