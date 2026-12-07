package com.iminling.rocketmq;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import org.apache.rocketmq.client.exception.MQClientException;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.client.producer.MessageQueueSelector;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.common.message.Message;
import org.apache.rocketmq.common.message.MessageQueue;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.IntStream;

class MqSenderTest {
    record Order(Long id) {}

    private final DefaultMQProducer producer = mock(DefaultMQProducer.class);

    private static SendResult ok() {
        var result = new SendResult();
        result.setSendStatus(SendStatus.SEND_OK);
        return result;
    }

    @Test
    void sendsJsonWithKeysDelayAndInterceptorProperties() throws Exception {
        when(producer.send(any(Message.class))).thenReturn(ok());
        MqInterceptor trace =
                new MqInterceptor() {
                    @Override
                    public void beforeSend(Message message) {
                        message.putUserProperty("X-Request-Id", "r1");
                    }
                };
        new MqSender(producer, List.of(trace))
                .send("order", "created", new Order(9L), SendOptions.keys("o-9").withDelayLevel(2));
        var captor = ArgumentCaptor.forClass(Message.class);
        verify(producer).send(captor.capture());
        Message message = captor.getValue();
        assertThat(message.getTopic()).isEqualTo("order");
        assertThat(message.getTags()).isEqualTo("created");
        assertThat(new String(message.getBody(), StandardCharsets.UTF_8)).isEqualTo("{\"id\":\"9\"}");
        assertThat(message.getKeys()).isEqualTo("o-9");
        assertThat(message.getDelayTimeLevel()).isEqualTo(2);
        assertThat(message.getUserProperty("X-Request-Id")).isEqualTo("r1");
    }

    @Test
    void sameOrderKeyAlwaysSelectsSameQueue() throws Exception {
        var selector = ArgumentCaptor.forClass(MessageQueueSelector.class);
        when(producer.send(any(Message.class), selector.capture(), any())).thenReturn(ok());
        new MqSender(producer, List.of()).send("order", "paid", "x", SendOptions.orderKey(42L));
        verify(producer).send(any(Message.class), any(MessageQueueSelector.class), eq("42"));
        List<MessageQueue> queues =
                IntStream.range(0, 8).mapToObj(i -> new MessageQueue("order", "b", i)).toList();
        MessageQueue first = selector.getValue().select(queues, null, "42");
        assertThat(selector.getValue().select(queues, null, "42")).isEqualTo(first);
    }

    @Test
    void wrapsFailureWithoutMessageContent() throws Exception {
        when(producer.send(any(Message.class))).thenThrow(new MQClientException("down", null));
        var sender = new MqSender(producer, List.of());
        assertThatThrownBy(() -> sender.send("order", "created", "13800000000"))
                .isInstanceOf(MqException.class)
                .hasMessageContaining("topic:order")
                .hasMessageNotContaining("13800000000");
        assertThat(sender.sendAsync("order", "created", "x"))
                .failsWithin(java.time.Duration.ofSeconds(1));
    }
}
