package com.iminling.rocketmq;

import org.apache.rocketmq.common.message.MessageExt;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Type;

/** 一个监听方法，负责把消息转换成方法参数并调用。 */
final class MqHandler {
    final MqListener listener;
    final String group;
    final String description;
    private final Object bean;
    private final Method method;
    private final Type[] types;

    MqHandler(Object bean, Method method, MqListener listener, String group) {
        this.bean = bean;
        this.method = method;
        this.listener = listener;
        this.group = group;
        this.description = method.getDeclaringClass().getName() + "." + method.getName();
        this.types = method.getGenericParameterTypes();
        validate();
    }

    // 只允许一个消息内容参数，外加可选的 MessageExt
    private void validate() {
        int payloads = 0;
        for (Type type : types) if (type != MessageExt.class) payloads++;
        if (types.length == 0 || types.length > 2 || payloads > 1)
            throw new IllegalStateException(
                    "@MqListener 方法只能声明一个消息内容参数和一个可选的 MessageExt 参数: " + description);
        method.setAccessible(true);
    }

    void invoke(MessageExt message) throws Throwable {
        Object[] args = new Object[types.length];
        for (int i = 0; i < types.length; i++)
            args[i] =
                    types[i] == MessageExt.class
                            ? message
                            : MqPayloads.read(message.getBody(), types[i]);
        try {
            method.invoke(bean, args);
        } catch (InvocationTargetException error) {
            throw error.getTargetException();
        }
    }
}
