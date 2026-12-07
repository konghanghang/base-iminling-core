package com.iminling.rocketmq;

import lombok.extern.slf4j.Slf4j;

import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.client.producer.MessageQueueSelector;
import org.apache.rocketmq.client.producer.SendCallback;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.common.message.Message;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** 发送消息；失败时抛出 {@link MqException}，日志不记录消息内容。 */
@Slf4j
public class MqSender {
    // 按顺序键选择队列，同一键始终进入同一队列
    private static final MessageQueueSelector BY_KEY =
            (queues, message, key) -> queues.get(Math.floorMod(key.hashCode(), queues.size()));

    private final DefaultMQProducer producer;
    private final List<MqInterceptor> interceptors;

    public MqSender(DefaultMQProducer producer, List<MqInterceptor> interceptors) {
        this.producer = producer;
        this.interceptors = List.copyOf(interceptors);
    }

    public SendResult send(String topic, String tag, Object payload) {
        return send(topic, tag, payload, SendOptions.NONE);
    }

    /** 同步发送；返回结果不是 SEND_OK 时消息已写入但未完成刷盘或同步，可能仍会被消费。 */
    public SendResult send(String topic, String tag, Object payload, SendOptions options) {
        Message message = message(topic, tag, payload, options);
        try {
            SendResult result =
                    options.orderKey() == null
                            ? producer.send(message)
                            : producer.send(message, BY_KEY, options.orderKey());
            if (result.getSendStatus() != SendStatus.SEND_OK)
                log.warn("消息已写入但状态为 {}, topic:{}, tag:{}, msgId:{}", result.getSendStatus(), topic, tag, result.getMsgId());
            return result;
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw failure(topic, tag, error);
        } catch (Exception error) {
            throw failure(topic, tag, error);
        }
    }

    public CompletableFuture<SendResult> sendAsync(String topic, String tag, Object payload) {
        return sendAsync(topic, tag, payload, SendOptions.NONE);
    }

    /** 异步发送，上下文在调用线程中写入消息。 */
    public CompletableFuture<SendResult> sendAsync(
            String topic, String tag, Object payload, SendOptions options) {
        Message message = message(topic, tag, payload, options);
        var future = new CompletableFuture<SendResult>();
        SendCallback callback =
                new SendCallback() {
                    @Override
                    public void onSuccess(SendResult result) {
                        future.complete(result);
                    }

                    @Override
                    public void onException(Throwable error) {
                        future.completeExceptionally(failure(topic, tag, error));
                    }
                };
        try {
            if (options.orderKey() == null) producer.send(message, callback);
            else producer.send(message, BY_KEY, options.orderKey(), callback);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            future.completeExceptionally(failure(topic, tag, error));
        } catch (Exception error) {
            future.completeExceptionally(failure(topic, tag, error));
        }
        return future;
    }

    private Message message(String topic, String tag, Object payload, SendOptions options) {
        Message message = new Message(topic, tag, MqPayloads.write(payload));
        if (!options.keys().isEmpty()) message.setKeys(options.keys());
        if (options.delayLevel() > 0) message.setDelayTimeLevel(options.delayLevel());
        interceptors.forEach(interceptor -> interceptor.beforeSend(message));
        return message;
    }

    private static MqException failure(String topic, String tag, Throwable error) {
        log.error("消息发送失败, topic:{}, tag:{}", topic, tag, error);
        return new MqException("消息发送失败, topic:" + topic + ", tag:" + tag, error);
    }
}
