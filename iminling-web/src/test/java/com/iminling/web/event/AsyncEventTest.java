package com.iminling.web.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.iminling.web.context.ContextHolder;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.List;
import java.util.concurrent.*;

class AsyncEventTest {
    record OrderPaid(long id) {}

    record Notify(long id) {}

    static class Listeners {
        final BlockingQueue<String> received = new LinkedBlockingQueue<>();
        final CountDownLatch release = new CountDownLatch(1);

        @AsyncEventListener
        public void onPaid(OrderPaid event) {
            received.add(Thread.currentThread().getName() + ":" + event.id() + ":" + ContextHolder.get("X-Tenant"));
            // 线程中的上下文不残留到下一个任务
            ContextHolder.put("leak", "x");
        }

        @AsyncEventListener(pool = "slow")
        public void onNotify(Notify event) throws InterruptedException {
            release.await(10, TimeUnit.SECONDS);
            received.add("notify:" + event.id() + ":" + Thread.currentThread().getName());
        }

        @AsyncEventListener(condition = "#event.id() > 100")
        public void onBigOrder(OrderPaid event) {
            received.add("big:" + event.id() + ":" + ContextHolder.get("leak"));
        }

        @AsyncEventListener
        public void failing(OrderPaid event) {
            throw new IllegalStateException("boom");
        }
    }

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(AsyncEventAutoConfiguration.class))
                    .withBean(Listeners.class)
                    .withPropertyValues("app.event.pools.slow.threads=1");

    @AfterEach
    void clear() {
        ContextHolder.clear();
    }

    @Test
    // 同一事件也会触发失败的监听器，其余监听器和发布方不受影响
    void runsInPoolWithPublisherContext() {
        runner.run(
                context -> {
                    var listeners = context.getBean(Listeners.class);
                    ContextHolder.put("X-Tenant", "t1");
                    context.publishEvent(new OrderPaid(1));
                    String first = listeners.received.poll(5, TimeUnit.SECONDS);
                    assertThat(first).startsWith("event-default-").endsWith(":1:t1");
                    ContextHolder.clear();
                    context.publishEvent(new OrderPaid(200));
                    List<String> next = List.of(
                            listeners.received.poll(5, TimeUnit.SECONDS),
                            listeners.received.poll(5, TimeUnit.SECONDS));
                    assertThat(next).anyMatch(value -> value.endsWith(":200:null"))
                            .contains("big:200:null");
                });
    }

    @Test
    void slowPoolDoesNotBlockOthers() {
        runner.withPropertyValues("app.event.pools.slow.threads=1", "app.event.pools.slow.queue=1")
                .run(
                        context -> {
                            var listeners = context.getBean(Listeners.class);
                            for (int i = 1; i <= 3; i++) context.publishEvent(new Notify(i));
                            context.publishEvent(new OrderPaid(5));
                            assertThat(listeners.received.poll(5, TimeUnit.SECONDS)).contains(":5:");
                            EventPools.Pool slow = context.getBean(EventPools.class).get("slow");
                            // 1 个执行中、1 个排队，第 3 个被丢弃
                            assertThat(slow.rejectedCount()).isEqualTo(1);
                            listeners.release.countDown();
                            assertThat(listeners.received.poll(5, TimeUnit.SECONDS)).startsWith("notify:1");
                            assertThat(listeners.received.poll(5, TimeUnit.SECONDS)).startsWith("notify:2");
                        });
    }

    @Test
    void callerRunsWhenConfigured() {
        runner.withPropertyValues(
                        "app.event.pools.slow.threads=1",
                        "app.event.pools.slow.queue=1",
                        "app.event.pools.slow.overflow=caller-runs")
                .run(
                        context -> {
                            var listeners = context.getBean(Listeners.class);
                            context.publishEvent(new Notify(1));
                            context.publishEvent(new Notify(2));
                            Future<?> publisher =
                                    Executors.newSingleThreadExecutor()
                                            .submit(() -> context.publishEvent(new Notify(3)));
                            Thread.sleep(200);
                            listeners.release.countDown();
                            publisher.get(5, TimeUnit.SECONDS);
                            List<String> all = List.of(
                                    listeners.received.poll(5, TimeUnit.SECONDS),
                                    listeners.received.poll(5, TimeUnit.SECONDS),
                                    listeners.received.poll(5, TimeUnit.SECONDS));
                            assertThat(all).anyMatch(value -> value.startsWith("notify:3:pool-"));
                        });
    }

    @Test
    void unknownPoolFailsAtStartup() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(AsyncEventAutoConfiguration.class))
                .withBean(Listeners.class)
                .withPropertyValues("app.event.pools.default.threads=1")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void publishesPoolMetrics() {
        var registry = new SimpleMeterRegistry();
        runner.withPropertyValues("app.event.pools.slow.threads=1")
                .run(
                        context -> {
                            context.getBean("eventPoolMetrics", io.micrometer.core.instrument.binder.MeterBinder.class)
                                    .bindTo(registry);
                            assertThat(registry.find("app.event.pool.queued").tag("pool", "slow").gauge()).isNotNull();
                            assertThat(registry.find("app.event.pool.rejected").tag("pool", "default").functionCounter()).isNotNull();
                        });
    }
}
