package com.iminling.rocketmq;

import com.iminling.rocketmq.context.ContextMqInterceptor;
import com.iminling.web.context.ContextHolder;
import com.iminling.web.context.ContextPropagator;

import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 配置 app.rocketmq.name-server 后启用发送与 {@link MqListener} 消费。 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "app.rocketmq", name = "name-server")
@EnableConfigurationProperties(RocketMqProperties.class)
public class RocketMqAutoConfiguration {
    @Bean(initMethod = "start", destroyMethod = "shutdown")
    @ConditionalOnMissingBean
    public DefaultMQProducer rocketMqProducer(
            RocketMqProperties properties,
            @Value("${spring.application.name:}") String applicationName) {
        String group = properties.getProducer().getGroup();
        if (group == null || group.isBlank()) group = applicationName;
        if (group == null || group.isBlank())
            throw new IllegalStateException(
                    "请配置 spring.application.name 或 app.rocketmq.producer.group");
        var producer = new DefaultMQProducer(group);
        producer.setNamesrvAddr(properties.getNameServer());
        if (properties.getNamespace() != null && !properties.getNamespace().isBlank())
            producer.setNamespace(properties.getNamespace());
        producer.setSendMsgTimeout((int) properties.getProducer().getSendTimeout().toMillis());
        producer.setRetryTimesWhenSendFailed(properties.getProducer().getRetryTimes());
        producer.setRetryTimesWhenSendAsyncFailed(properties.getProducer().getRetryTimes());
        return producer;
    }

    @Bean
    @ConditionalOnMissingBean
    public MqSender mqSender(DefaultMQProducer producer, ObjectProvider<MqInterceptor> interceptors) {
        return new MqSender(producer, interceptors.orderedStream().toList());
    }

    @Bean
    public static MqListenerRegistrar mqListenerRegistrar() {
        return new MqListenerRegistrar();
    }

    @Bean
    public MqListenerContainer mqListenerContainer(
            MqListenerRegistrar registrar,
            RocketMqProperties properties,
            @Value("${spring.application.name:}") String applicationName,
            ObjectProvider<MqInterceptor> interceptors) {
        return new MqListenerContainer(
                registrar, properties, applicationName, interceptors.orderedStream().toList());
    }

    /** 引入 iminling-web 时随消息传递上下文，透传哪些键由上下文传播的配置决定。 */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(ContextHolder.class)
    static class ContextConfiguration {
        @Bean
        @ConditionalOnMissingBean
        public ContextMqInterceptor contextMqInterceptor(ObjectProvider<ContextPropagator> propagators) {
            return new ContextMqInterceptor(propagators.orderedStream().toList());
        }
    }
}
