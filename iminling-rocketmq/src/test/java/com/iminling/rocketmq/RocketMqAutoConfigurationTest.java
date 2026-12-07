package com.iminling.rocketmq;

import static org.assertj.core.api.Assertions.assertThat;

import com.iminling.rocketmq.context.ContextMqInterceptor;

import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class RocketMqAutoConfigurationTest {
    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(RocketMqAutoConfiguration.class));

    @Test
    void disabledWithoutNameServer() {
        runner.run(context -> assertThat(context).doesNotHaveBean(MqSender.class));
    }

    @Test
    void configuresProducerFromProperties() {
        runner.withPropertyValues(
                        "app.rocketmq.name-server=127.0.0.1:1",
                        "app.rocketmq.namespace=test",
                        "app.rocketmq.producer.send-timeout=5s",
                        "spring.application.name=order-service")
                .run(
                        context -> {
                            assertThat(context).hasSingleBean(MqSender.class).hasSingleBean(ContextMqInterceptor.class);
                            DefaultMQProducer producer = context.getBean(DefaultMQProducer.class);
                            // 命名空间由客户端加在组名前
                            assertThat(producer.getProducerGroup()).isEqualTo("test%order-service");
                            assertThat(producer.getNamespace()).isEqualTo("test");
                            assertThat(producer.getSendMsgTimeout()).isEqualTo(5000);
                        });
    }

    static class Listener {
        @MqListener(topic = "order")
        public void on(String text) {}
    }

    @Test
    void consumersCanBeDisabled() {
        runner.withBean(Listener.class)
                .withPropertyValues(
                        "app.rocketmq.name-server=127.0.0.1:1",
                        "spring.application.name=a",
                        "app.rocketmq.consumer.enabled=false")
                .run(
                        context -> {
                            assertThat(context).hasNotFailed();
                            assertThat(context.getBean(MqListenerContainer.class).isRunning()).isFalse();
                        });
    }

    @Test
    void failsWithoutProducerGroup() {
        runner.withPropertyValues("app.rocketmq.name-server=127.0.0.1:1")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void worksWithoutWebModule() {
        runner.withClassLoader(new FilteredClassLoader("com.iminling.web"))
                .withPropertyValues("app.rocketmq.name-server=127.0.0.1:1", "spring.application.name=a")
                .run(
                        context ->
                                assertThat(context)
                                        .hasNotFailed()
                                        .doesNotHaveBean(ContextMqInterceptor.class));
    }
}
