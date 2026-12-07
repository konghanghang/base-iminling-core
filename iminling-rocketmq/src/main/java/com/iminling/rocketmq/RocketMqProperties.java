package com.iminling.rocketmq;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/** RocketMQ 配置，配置 name-server 后启用。 */
@Getter
@Setter
@ConfigurationProperties("app.rocketmq")
public class RocketMqProperties {
    /** NameServer 地址，多个用分号分隔。 */
    private String nameServer;
    /** 命名空间，多个环境共用一套集群时用于隔离主题和消费组。 */
    private String namespace;

    private Producer producer = new Producer();
    private Consumer consumer = new Consumer();

    @Getter
    @Setter
    public static class Producer {
        /** 发送组，默认为服务名。 */
        private String group;
        private Duration sendTimeout = Duration.ofSeconds(3);
        /** 同步发送失败后的重试次数。 */
        private int retryTimes = 2;
    }

    @Getter
    @Setter
    public static class Consumer {
        /** 是否启动 @MqListener 消费者；单元测试等不连接 Broker 的场景可关闭，发送不受影响。 */
        private boolean enabled = true;
        /** 每个消费组的消费线程数。 */
        private int threads = 20;
        /** 最大重试次数，超过后进入死信队列；广播消费不重试。 */
        private int maxReconsumeTimes = 16;
    }
}
