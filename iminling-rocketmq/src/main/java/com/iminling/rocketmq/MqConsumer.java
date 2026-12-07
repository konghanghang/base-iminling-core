package com.iminling.rocketmq;

import lombok.extern.slf4j.Slf4j;

import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.ConsumeOrderlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.client.consumer.listener.MessageListenerOrderly;
import org.apache.rocketmq.client.exception.MQClientException;
import org.apache.rocketmq.common.message.MessageExt;
import org.apache.rocketmq.remoting.protocol.heartbeat.MessageModel;

import java.util.*;
import java.util.stream.Collectors;

/** 一个消费组：订阅组内方法声明的主题和标签，按主题、标签分发到对应方法。 */
@Slf4j
final class MqConsumer {
    private static final String ANY = "*";

    final String group;
    final ConsumeMode mode;
    private final Map<String, Map<String, MqHandler>> handlers = new LinkedHashMap<>();
    private final List<MqInterceptor> interceptors;
    private DefaultMQPushConsumer consumer;

    MqConsumer(String group, List<MqHandler> members, List<MqInterceptor> interceptors) {
        this.group = group;
        this.mode = members.get(0).listener.mode();
        this.interceptors = List.copyOf(interceptors);
        for (MqHandler handler : members) register(handler);
    }

    private void register(MqHandler handler) {
        if (handler.listener.mode() != mode)
            throw new IllegalStateException(
                    "消费组 " + group + " 中的方法消费方式不一致: " + handler.description);
        MqHandler previous =
                handlers.computeIfAbsent(handler.listener.topic(), topic -> new LinkedHashMap<>())
                        .putIfAbsent(handler.listener.tag(), handler);
        if (previous != null)
            throw new IllegalStateException(
                    "主题 " + handler.listener.topic() + " 标签 " + handler.listener.tag()
                            + " 在消费组 " + group + " 中重复监听: " + previous.description + ", "
                            + handler.description);
    }

    // 有方法监听 * 时订阅全部标签，否则按名称排序订阅声明的标签，保证同组各实例订阅一致
    Map<String, String> subscriptions() {
        Map<String, String> result = new LinkedHashMap<>();
        handlers.forEach(
                (topic, tags) ->
                        result.put(
                                topic,
                                tags.containsKey(ANY)
                                        ? ANY
                                        : tags.keySet().stream().sorted().collect(Collectors.joining(" || "))));
        return result;
    }

    void start(RocketMqProperties properties) throws MQClientException {
        var push = new DefaultMQPushConsumer(group);
        push.setNamesrvAddr(properties.getNameServer());
        if (properties.getNamespace() != null && !properties.getNamespace().isBlank())
            push.setNamespace(properties.getNamespace());
        push.setMessageModel(
                mode == ConsumeMode.BROADCASTING ? MessageModel.BROADCASTING : MessageModel.CLUSTERING);
        int threads = properties.getConsumer().getThreads();
        push.setConsumeThreadMin(threads);
        push.setConsumeThreadMax(threads);
        push.setMaxReconsumeTimes(properties.getConsumer().getMaxReconsumeTimes());
        for (var entry : subscriptions().entrySet()) push.subscribe(entry.getKey(), entry.getValue());
        if (mode == ConsumeMode.ORDERLY)
            push.registerMessageListener(
                    (MessageListenerOrderly)
                            (messages, context) ->
                                    consumeAll(messages)
                                            ? ConsumeOrderlyStatus.SUCCESS
                                            : ConsumeOrderlyStatus.SUSPEND_CURRENT_QUEUE_A_MOMENT);
        else
            push.registerMessageListener(
                    (MessageListenerConcurrently)
                            (messages, context) ->
                                    consumeAll(messages)
                                            ? ConsumeConcurrentlyStatus.CONSUME_SUCCESS
                                            : ConsumeConcurrentlyStatus.RECONSUME_LATER);
        push.start();
        consumer = push;
        log.info("消费组已启动, group:{}, mode:{}, subscriptions:{}", group, mode, subscriptions());
    }

    void shutdown() {
        if (consumer != null) consumer.shutdown();
    }

    private boolean consumeAll(List<MessageExt> messages) {
        for (MessageExt message : messages) if (!consume(message)) return false;
        return true;
    }

    /** 处理一条消息，返回是否成功；日志只记录消息 ID，不记录内容。 */
    boolean consume(MessageExt message) {
        Throwable error = null;
        try {
            for (MqInterceptor interceptor : interceptors) interceptor.beforeConsume(message);
            handler(message).invoke(message);
        } catch (Throwable failure) {
            error = failure;
            log.error(
                    "消息消费失败, group:{}, topic:{}, tag:{}, msgId:{}, reconsumeTimes:{}",
                    group,
                    message.getTopic(),
                    message.getTags(),
                    message.getMsgId(),
                    message.getReconsumeTimes(),
                    failure);
        } finally {
            afterConsume(message, error);
        }
        return error == null;
    }

    private MqHandler handler(MessageExt message) {
        Map<String, MqHandler> tags = handlers.getOrDefault(message.getTopic(), Map.of());
        MqHandler handler = message.getTags() == null ? null : tags.get(message.getTags());
        if (handler == null) handler = tags.get(ANY);
        if (handler == null)
            throw new IllegalStateException(
                    "没有监听方法, topic:" + message.getTopic() + ", tag:" + message.getTags());
        return handler;
    }

    // 逆序执行，保证后执行的前置处理先清理
    private void afterConsume(MessageExt message, Throwable error) {
        for (int i = interceptors.size() - 1; i >= 0; i--) {
            try {
                interceptors.get(i).afterConsume(message, error);
            } catch (RuntimeException failure) {
                log.error("消费后处理失败, msgId:{}", message.getMsgId(), failure);
            }
        }
    }
}
