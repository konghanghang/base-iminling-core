package com.iminling.script.spi;

import java.util.concurrent.Callable;

/** 在调用线程上包装任务，用于向脚本执行线程传递上下文；MDC 由引擎传递。 */
@FunctionalInterface
public interface ScriptTaskWrapper {
    <T> Callable<T> wrap(Callable<T> task);
}
