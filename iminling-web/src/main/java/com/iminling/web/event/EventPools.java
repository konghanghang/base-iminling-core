package com.iminling.web.event;

import lombok.extern.slf4j.Slf4j;

import org.springframework.context.SmartLifecycle;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** 按名称管理异步事件线程池；每个池线程数固定、队列有界。 */
@Slf4j
public class EventPools implements SmartLifecycle {
    public static final String DEFAULT = "default";

    /** 在 Web 服务停止接收请求之后再停止，减少关闭期间被丢弃的事件。 */
    public static final int PHASE = SmartLifecycle.DEFAULT_PHASE - 4096;

    private final Map<String, Pool> pools = new LinkedHashMap<>();
    private final Duration shutdownTimeout;
    private volatile boolean running;

    public EventPools(AsyncEventProperties properties) {
        Map<String, AsyncEventProperties.Pool> configured = new LinkedHashMap<>(properties.getPools());
        configured.putIfAbsent(DEFAULT, new AsyncEventProperties.Pool());
        configured.forEach((name, config) -> pools.put(name, new Pool(name, config)));
        this.shutdownTimeout = properties.getShutdownTimeout();
    }

    /** 返回指定线程池，未配置时抛出异常。 */
    public Pool get(String name) {
        Pool pool = pools.get(name);
        if (pool == null)
            throw new IllegalStateException("未配置异步事件线程池 app.event.pools." + name);
        return pool;
    }

    public Collection<Pool> all() {
        return Collections.unmodifiableCollection(pools.values());
    }

    @Override
    public void start() {
        running = true;
    }

    // 先停止接收新事件，在超时内等待已排队的事件执行完，剩余的放弃并记录数量
    @Override
    public void stop() {
        running = false;
        pools.values().forEach(pool -> pool.executor.shutdown());
        long deadline = System.nanoTime() + shutdownTimeout.toNanos();
        for (Pool pool : pools.values()) {
            try {
                long remaining = deadline - System.nanoTime();
                if (!pool.executor.awaitTermination(Math.max(remaining, 0), TimeUnit.NANOSECONDS))
                    log.error("关闭时异步事件未执行完, pool:{}, 放弃数量:{}", pool.name, pool.executor.shutdownNow().size());
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                pool.executor.shutdownNow();
            }
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return PHASE;
    }

    /** 一个线程池。 */
    public static final class Pool {
        private final String name;
        private final AsyncEventProperties.Overflow overflow;
        private final ThreadPoolExecutor executor;
        private final AtomicLong rejected = new AtomicLong();

        Pool(String name, AsyncEventProperties.Pool config) {
            if (config.getThreads() < 1 || config.getQueue() < 1)
                throw new IllegalStateException("异步事件线程池 " + name + " 的 threads 和 queue 必须大于 0");
            this.name = name;
            this.overflow = config.getOverflow();
            AtomicInteger index = new AtomicInteger();
            this.executor =
                    new ThreadPoolExecutor(
                            config.getThreads(),
                            config.getThreads(),
                            0,
                            TimeUnit.MILLISECONDS,
                            new ArrayBlockingQueue<>(config.getQueue()),
                            task -> new Thread(task, "event-" + name + "-" + index.incrementAndGet()));
        }

        /** 提交任务；队列满或已关闭时按溢出策略处理，不向发布方抛出异常。 */
        void execute(Runnable task, String listener, String eventType) {
            try {
                executor.execute(task);
            } catch (RejectedExecutionException error) {
                rejected.incrementAndGet();
                if (overflow == AsyncEventProperties.Overflow.CALLER_RUNS && !executor.isShutdown()) {
                    log.warn("异步事件队列已满，由发布方线程执行, pool:{}, listener:{}, event:{}", name, listener, eventType);
                    task.run();
                } else {
                    log.error("异步事件被丢弃, pool:{}, listener:{}, event:{}, shutdown:{}", name, listener, eventType, executor.isShutdown());
                }
            }
        }

        public String name() {
            return name;
        }

        public int activeCount() {
            return executor.getActiveCount();
        }

        public int queueSize() {
            return executor.getQueue().size();
        }

        public long rejectedCount() {
            return rejected.get();
        }
    }
}
