package com.iminling.rocketmq;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.iminling.web.context.ContextHolder;
import com.iminling.web.context.HeaderContextPropagator;

import org.apache.rocketmq.common.message.MessageExt;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

/** 连接真实 Broker 的端到端测试，未指定 -Drocketmq.it.name-server 时跳过。 */
class RocketMqBrokerTest {
    private static final String NAME_SERVER = System.getProperty("rocketmq.it.name-server");
    private static final String TOPIC = "iminling-it";

    record Order(Long id, String name) {}

    static class Listeners {
        static final BlockingQueue<String> RECEIVED = new LinkedBlockingQueue<>();
        static final ConcurrentHashMap<String, Integer> ATTEMPTS = new ConcurrentHashMap<>();

        @MqListener(topic = TOPIC, tag = "created")
        public void created(Order order) {
            RECEIVED.add("created:" + order.id() + ":" + ContextHolder.get("X-Route-Tag"));
        }

        // 第一次失败，重试后成功
        @MqListener(topic = TOPIC, tag = "retry")
        public void retry(String text, MessageExt message) {
            if (ATTEMPTS.merge(text, 1, Integer::sum) == 1) throw new IllegalStateException("first");
            RECEIVED.add("retry:" + text + ":" + message.getReconsumeTimes());
        }

        @MqListener(topic = TOPIC + "-orderly", mode = ConsumeMode.ORDERLY)
        public void orderly(String text) {
            RECEIVED.add("orderly:" + text);
        }
    }

    @BeforeAll
    static void requireBroker() {
        assumeTrue(NAME_SERVER != null, "未指定 rocketmq.it.name-server，跳过");
    }

    @Test
    void sendsAndConsumesThroughBroker() {
        String namespace = "it" + UUID.randomUUID().toString().substring(0, 8);
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RocketMqAutoConfiguration.class))
                .withPropertyValues(
                        "app.rocketmq.name-server=" + NAME_SERVER,
                        "app.rocketmq.namespace=" + namespace,
                        "spring.application.name=iminling-it")
                .withBean(HeaderContextPropagator.class, () -> new HeaderContextPropagator(List.of("X-Route-Tag")))
                .withBean(Listeners.class)
                .run(
                        context -> {
                            MqSender sender = context.getBean(MqSender.class);
                            ContextHolder.put("X-Route-Tag", "gray");
                            try {
                                sender.send(TOPIC, "created", new Order(1L, "a"));
                            } finally {
                                ContextHolder.clear();
                            }
                            sender.sendAsync(TOPIC, "retry", "r1").get(10, TimeUnit.SECONDS);
                            for (int i = 0; i < 5; i++)
                                sender.send(TOPIC + "-orderly", null, "o" + i, SendOptions.orderKey("k"));

                            List<String> received = new CopyOnWriteArrayList<>();
                            long deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos();
                            while (received.size() < 7 && System.nanoTime() < deadline) {
                                String next = Listeners.RECEIVED.poll(1, TimeUnit.SECONDS);
                                if (next != null) received.add(next);
                            }
                            assertThat(received)
                                    .contains("created:1:gray", "retry:r1:1")
                                    .filteredOn(value -> value.startsWith("orderly:"))
                                    .containsExactly("orderly:o0", "orderly:o1", "orderly:o2", "orderly:o3", "orderly:o4");
                        });
    }
}
