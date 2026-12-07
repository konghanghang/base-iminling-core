package com.iminling.rocketmq.context;

import com.iminling.rocketmq.MqInterceptor;
import com.iminling.web.context.ContextHolder;
import com.iminling.web.context.ContextPropagator;

import org.apache.rocketmq.common.message.Message;
import org.apache.rocketmq.common.message.MessageExt;
import org.springframework.core.Ordered;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 发送时把 ContextHolder 中的上下文写入消息属性，消费时恢复，处理完清理；最先执行，其他拦截器可读取上下文。 */
public class ContextMqInterceptor implements MqInterceptor, Ordered {
    private final List<ContextPropagator> propagators;

    public ContextMqInterceptor(List<ContextPropagator> propagators) {
        this.propagators = List.copyOf(propagators);
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public void beforeSend(Message message) {
        Map<String, String> context = ContextHolder.getAll();
        if (context.isEmpty()) return;
        propagators.forEach(
                propagator ->
                        propagator.inject(
                                context,
                                (name, value) -> {
                                    if (isPlain(value) && message.getUserProperty(name) == null)
                                        message.putUserProperty(name, value);
                                }));
    }

    @Override
    public void beforeConsume(MessageExt message) {
        Map<String, String> values = new LinkedHashMap<>();
        propagators.forEach(propagator -> propagator.extract(message::getUserProperty, values));
        ContextHolder.setAll(values);
    }

    @Override
    public void afterConsume(MessageExt message, Throwable error) {
        ContextHolder.clear();
    }

    // RocketMQ 用控制字符分隔属性，含控制字符的值不传递
    private static boolean isPlain(String value) {
        return !value.isEmpty() && value.chars().noneMatch(c -> c < 0x20 || c == 0x7f);
    }
}
