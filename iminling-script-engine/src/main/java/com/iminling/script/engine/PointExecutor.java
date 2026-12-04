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
 * <p>准入由信号量控制，许可数为线程数加队列长度；脚本未真正结束前不归还许可。
 */
final class PointExecutor {
    private final PointDefinition point;
    private final ThreadPoolExecutor pool;
    private final Semaphore permits;

    PointExecutor(PointDefinition point) {
        this.point = point;
        int threads = point.getSettings().maxConcurrency();
        this.permits = new Semaphore(threads + point.getSettings().queueCapacity());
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
     * @throws ExecutionException 任务自身抛出的异常
     */
    <T> T execute(Callable<T> callable, long deadline) throws ExecutionException {
        if (!permits.tryAcquire()) throw rejected(null);
        Task<T> task = new Task<>(withMdc(callable), permits);
        try {
            pool.execute(task);
        } catch (RejectedExecutionException error) {
            task.release();
            throw rejected(error);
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
        private final Semaphore permits;
        private final FutureTask<T> future;

        private Task(Callable<T> callable, Semaphore permits) {
            this.permits = permits;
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
            if (released.compareAndSet(false, true)) permits.release();
        }
    }
}
