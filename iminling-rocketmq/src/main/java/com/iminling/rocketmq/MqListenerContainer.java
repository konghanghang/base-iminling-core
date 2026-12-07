package com.iminling.rocketmq;

import lombok.extern.slf4j.Slf4j;

import org.springframework.context.SmartLifecycle;

import java.util.*;

/** 应用启动完成后按消费组创建并启动消费者，连不上 NameServer 时启动失败；关闭时先于发送端停止。 */
@Slf4j
public class MqListenerContainer implements SmartLifecycle {
    private final MqListenerRegistrar registrar;
    private final RocketMqProperties properties;
    private final String applicationName;
    private final List<MqInterceptor> interceptors;
    private final List<MqConsumer> consumers = new ArrayList<>();
    private volatile boolean running;

    public MqListenerContainer(
            MqListenerRegistrar registrar,
            RocketMqProperties properties,
            String applicationName,
            List<MqInterceptor> interceptors) {
        this.registrar = registrar;
        this.properties = properties;
        this.applicationName = applicationName;
        this.interceptors = List.copyOf(interceptors);
    }

    /** 按消费组归并监听方法并校验，全部通过后才创建消费者。 */
    List<MqConsumer> build() {
        Map<String, List<MqHandler>> groups = new LinkedHashMap<>();
        for (var endpoint : registrar.endpoints()) {
            String group = group(endpoint.listener(), endpoint.method().toString());
            groups.computeIfAbsent(group, key -> new ArrayList<>())
                    .add(new MqHandler(endpoint.bean(), endpoint.method(), endpoint.listener(), group));
        }
        List<MqConsumer> result = new ArrayList<>();
        groups.forEach((group, members) -> result.add(new MqConsumer(group, members, interceptors)));
        return result;
    }

    private String group(MqListener listener, String method) {
        if (!listener.group().isBlank()) return listener.group();
        if (applicationName == null || applicationName.isBlank())
            throw new IllegalStateException(
                    "未配置 spring.application.name，@MqListener 需要显式指定 group: " + method);
        return applicationName + "-" + listener.topic();
    }

    @Override
    public synchronized void start() {
        List<MqConsumer> built = build();
        try {
            for (MqConsumer consumer : built) {
                consumer.start(properties);
                consumers.add(consumer);
            }
        } catch (Exception error) {
            stop();
            throw new IllegalStateException("RocketMQ 消费者启动失败", error);
        }
        running = true;
    }

    @Override
    public boolean isAutoStartup() {
        return properties.getConsumer().isEnabled();
    }

    @Override
    public synchronized void stop() {
        consumers.forEach(MqConsumer::shutdown);
        consumers.clear();
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
