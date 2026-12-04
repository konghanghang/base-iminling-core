package com.iminling.script.engine;

import com.iminling.script.api.ScriptException;
import com.iminling.script.api.ScriptException.Reason;

import org.slf4j.MDC;

import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 单个扩展点独立的有界线程池，避免一个扩展点的脚本卡住时影响其他扩展点。
 *
 * <p>准入由信号量控制，许可数为线程数加队列长度；脚本未真正结束前不归还许可。声明隔离维度时，另按维度值限制占用。
 */
final class PointExecutor {
    private final PointDefinition point;
    private final ThreadPoolExecutor pool;
    private final Semaphore permits;
    private final ConcurrentMap<String, Integer> usage = new ConcurrentHashMap<>();

    PointExecutor(PointDefinition point) {
        this.point = point;
        int threads = point.getMaxConcurrency();
        this.permits = new Semaphore(threads + point.getQueueCapacity());
        AtomicInteger sequence = new AtomicInteger();
        this.pool =
                new ThreadPoolExecutor(
                        threads,
                        threads,
                        60,
                        TimeUnit.SECONDS,
                        new LinkedBlockingQueue<>(),
                        task -> newThread(task, sequence.incrementAndGet()));
        pool.allowCoreThreadTimeOut(true);
    }

    // 不继承首个调用方的 InheritableThreadLocal
    private Thread newThread(Runnable task, int sequence) {
        Thread thread =
                new Thread(null, task, "script-" + point.getName() + "-" + sequence, 0, false);
        thread.setDaemon(true);
        thread.setContextClassLoader(point.getType().getClassLoader());
        return thread;
    }

    /**
     * 在截止时间前等待结果，超时后中断脚本线程。
     *
     * @param key 隔离维度值，为 null 时只受总量限制
     * @throws ExecutionException 任务自身抛出的异常
     */
    <T> T execute(Callable<T> callable, String key, long deadline) throws ExecutionException {
        if (key != null && !acquire(key))
            throw new ScriptException(
                    Reason.REJECTED,
                    "扩展点 " + point.getName() + " 中 " + point.getSettings().isolateBy() + "=" + key
                            + " 的调用超过占用上限 " + point.getMaxPerKey());
        if (!permits.tryAcquire()) {
            if (key != null) release(key);
            throw rejected(null);
        }
        Task<T> task =
                new Task<>(
                        withMdc(callable),
                        () -> {
                            permits.release();
                            if (key != null) release(key);
                        });
        try {
            pool.execute(task);
        } catch (RejectedExecutionException error) {
            task.release();
            throw rejected(error);
        } catch (Error error) {
            // 系统线程耗尽时创建线程会抛出 OutOfMemoryError
            task.release();
            throw error;
        }
        try {
            return task.future.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException error) {
            cancel(task);
            throw new ScriptException(
                    Reason.TIMEOUT,
                    "扩展点 " + point.getName() + " 执行超过 " + point.getTimeout().toMillis() + " 毫秒");
        } catch (InterruptedException error) {
            cancel(task);
            Thread.currentThread().interrupt();
            throw new ScriptException(
                    Reason.INTERRUPTED, "等待扩展点 " + point.getName() + " 时被中断", error);
        } catch (CancellationException error) {
            throw new ScriptException(Reason.REJECTED, "脚本运行时已关闭", error);
        }
    }

    private boolean acquire(String key) {
        boolean[] acquired = {false};
        usage.compute(
                key,
                (name, count) -> {
                    int current = count == null ? 0 : count;
                    if (current >= point.getMaxPerKey()) return count;
                    acquired[0] = true;
                    return current + 1;
                });
        return acquired[0];
    }

    // 归零时移除，避免不活跃的维度值一直占用内存
    private void release(String key) {
        usage.computeIfPresent(key, (name, count) -> count == 1 ? null : count - 1);
    }

    private ScriptException rejected(Throwable cause) {
        return new ScriptException(
                Reason.REJECTED, "扩展点 " + point.getName() + " 执行线程已占满或已关闭", cause);
    }

    private void cancel(Task<?> task) {
        task.future.cancel(true);
        if (pool.remove(task)) task.release();
    }

    // 关闭时取消仍在排队的任务，避免调用方等到超时
    void close() {
        for (Runnable task : pool.shutdownNow()) ((Task<?>) task).future.cancel(false);
    }

    private static <T> Callable<T> withMdc(Callable<T> task) {
        Map<String, String> context = MDC.getCopyOfContextMap();
        return () -> {
            if (context != null) MDC.setContextMap(context);
            try {
                return task.call();
            } finally {
                MDC.clear();
            }
        };
    }

    private static final class Task<T> implements Runnable {
        private final AtomicBoolean released = new AtomicBoolean();
        private final Runnable onRelease;
        private final FutureTask<T> future;

        private Task(Callable<T> callable, Runnable onRelease) {
            this.onRelease = onRelease;
            // 在结果对调用方可见之前归还许可，串行调用不会被误拒
            this.future =
                    new FutureTask<>(
                            () -> {
                                try {
                                    return callable.call();
                                } finally {
                                    release();
                                }
                            });
        }

        // 执行前已取消的任务不会进入 callable，在这里归还许可
        @Override
        public void run() {
            try {
                future.run();
            } finally {
                release();
            }
        }

        private void release() {
            if (released.compareAndSet(false, true)) onRelease.run();
        }
    }
}
