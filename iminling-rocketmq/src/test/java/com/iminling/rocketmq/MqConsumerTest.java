package com.iminling.rocketmq;

import static org.assertj.core.api.Assertions.*;

import org.apache.rocketmq.common.message.MessageExt;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

class MqConsumerTest {
    record Item(Long id, String name) {}

    static class Orders {
        final List<Object> received = new ArrayList<>();

        @MqListener(topic = "order", tag = "created")
        public void created(List<Item> items, MessageExt message) {
            received.add(items);
            received.add(message.getMsgId());
        }

        @MqListener(topic = "order")
        public void others(String text) {
            received.add("other:" + text);
        }

        @MqListener(topic = "order", tag = "failed")
        public void failed(Item item) {
            throw new IllegalStateException("boom");
        }
    }

    private static MqConsumer single(Object bean, MqInterceptor... interceptors) {
        var registrar = new MqListenerRegistrar();
        registrar.postProcessAfterInitialization(bean, "bean");
        var container =
                new MqListenerContainer(registrar, new RocketMqProperties(), "app", List.of(interceptors));
        List<MqConsumer> consumers = container.build();
        assertThat(consumers).hasSize(1);
        return consumers.get(0);
    }

    static MessageExt message(String topic, String tag, String body) {
        var message = new MessageExt();
        message.setTopic(topic);
        message.setTags(tag);
        message.setMsgId("m-" + tag);
        message.setBody(body.getBytes(StandardCharsets.UTF_8));
        return message;
    }

    @Test
    void dispatchesByTagWithWildcardFallback() {
        var orders = new Orders();
        MqConsumer consumer = single(orders);
        assertThat(consumer.group).isEqualTo("app-order");
        assertThat(consumer.subscriptions()).containsEntry("order", "*");
        assertThat(consumer.consume(message("order", "created", "[{\"id\":\"7\",\"name\":\"a\"}]")))
                .isTrue();
        assertThat(consumer.consume(message("order", "paid", "hello"))).isTrue();
        assertThat(orders.received)
                .containsExactly(List.of(new Item(7L, "a")), "m-created", "other:hello");
    }

    @Test
    void failuresAreReportedAndCleanedUp() {
        var orders = new Orders();
        List<String> events = new ArrayList<>();
        MqInterceptor interceptor =
                new MqInterceptor() {
                    @Override
                    public void beforeConsume(MessageExt message) {
                        events.add("before");
                    }

                    @Override
                    public void afterConsume(MessageExt message, Throwable error) {
                        events.add("after:" + (error == null ? "ok" : error.getClass().getSimpleName()));
                    }
                };
        MqConsumer consumer = single(orders, interceptor);
        assertThat(consumer.consume(message("order", "failed", "{\"id\":\"1\"}"))).isFalse();
        // 消息体不是合法 JSON 时不调用业务方法
        assertThat(consumer.consume(message("order", "created", "not-json"))).isFalse();
        assertThat(orders.received).isEmpty();
        assertThat(events)
                .containsExactly(
                        "before", "after:IllegalStateException", "before", events.get(3));
        assertThat(events.get(3)).startsWith("after:").isNotEqualTo("after:ok");
    }

    static class SpecificTags {
        @MqListener(topic = "user", tag = "a")
        public void a(String text) {}

        @MqListener(topic = "user", tag = "b")
        public void b(String text) {}
    }

    @Test
    void subscribesOnlyDeclaredTags() {
        assertThat(single(new SpecificTags()).subscriptions()).containsEntry("user", "a || b");
    }

    static class Duplicate {
        @MqListener(topic = "user", tag = "a")
        public void first(String text) {}

        @MqListener(topic = "user", tag = "a")
        public void second(String text) {}
    }

    static class MixedModes {
        @MqListener(topic = "user", tag = "a")
        public void clustering(String text) {}

        @MqListener(topic = "user", tag = "b", mode = ConsumeMode.BROADCASTING)
        public void broadcasting(String text) {}
    }

    static class BadSignature {
        @MqListener(topic = "user")
        public void two(String a, String b) {}
    }

    @Test
    void rejectsInvalidListenersAtStartup() {
        assertThatThrownBy(() -> single(new Duplicate())).hasMessageContaining("重复监听");
        assertThatThrownBy(() -> single(new MixedModes())).hasMessageContaining("消费方式不一致");
        assertThatThrownBy(() -> single(new BadSignature())).hasMessageContaining("只能声明一个消息内容参数");
    }

    @Test
    void requiresGroupWithoutApplicationName() {
        var registrar = new MqListenerRegistrar();
        registrar.postProcessAfterInitialization(new SpecificTags(), "bean");
        var container = new MqListenerContainer(registrar, new RocketMqProperties(), "", List.of());
        assertThatThrownBy(container::build).hasMessageContaining("spring.application.name");
    }
}
