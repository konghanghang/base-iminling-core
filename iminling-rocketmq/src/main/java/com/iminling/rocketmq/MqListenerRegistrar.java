package com.iminling.rocketmq;

import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.annotation.AnnotatedElementUtils;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 收集 Bean 上的 {@link MqListener} 方法，由 {@link MqListenerContainer} 启动消费。 */
public class MqListenerRegistrar implements BeanPostProcessor {
    record Endpoint(Object bean, Method method, MqListener listener) {}

    private final List<Endpoint> endpoints = new ArrayList<>();

    @Override
    public Object postProcessAfterInitialization(Object bean, String name) {
        Class<?> type = AopUtils.getTargetClass(bean);
        Map<Method, MqListener> methods =
                MethodIntrospector.selectMethods(
                        type,
                        (MethodIntrospector.MetadataLookup<MqListener>)
                                method -> AnnotatedElementUtils.findMergedAnnotation(method, MqListener.class));
        // 通过代理调用，保证事务等切面生效
        methods.forEach(
                (method, listener) ->
                        endpoints.add(
                                new Endpoint(
                                        bean,
                                        AopUtils.selectInvocableMethod(method, bean.getClass()),
                                        listener)));
        return bean;
    }

    synchronized List<Endpoint> endpoints() {
        return List.copyOf(endpoints);
    }
}
