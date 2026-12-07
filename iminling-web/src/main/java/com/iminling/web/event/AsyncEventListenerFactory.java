package com.iminling.web.event;

import com.iminling.web.context.ContextSnapshot;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.PayloadApplicationEvent;
import org.springframework.context.event.ApplicationListenerMethodAdapter;
import org.springframework.context.event.EventListenerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;

import java.lang.reflect.Method;

/** 为 {@link AsyncEventListener} 方法创建在线程池中执行的监听器。 */
@Slf4j
public class AsyncEventListenerFactory implements EventListenerFactory, Ordered {
    // 工厂在容器早期创建，线程池延迟到注册监听器时获取，保证配置已绑定
    private final ObjectProvider<EventPools> pools;

    public AsyncEventListenerFactory(ObjectProvider<EventPools> pools) {
        this.pools = pools;
    }

    @Override
    public int getOrder() {
        return 0;
    }

    @Override
    public boolean supportsMethod(Method method) {
        return AnnotatedElementUtils.hasAnnotation(method, AsyncEventListener.class);
    }

    @Override
    public ApplicationListener<?> createApplicationListener(String beanName, Class<?> type, Method method) {
        AsyncEventListener annotation = AnnotatedElementUtils.findMergedAnnotation(method, AsyncEventListener.class);
        return new Adapter(beanName, type, method, pools.getObject().get(annotation.pool()));
    }

    private static final class Adapter extends ApplicationListenerMethodAdapter {
        private final EventPools.Pool pool;
        private final String description;

        Adapter(String beanName, Class<?> type, Method method, EventPools.Pool pool) {
            super(beanName, type, method);
            this.pool = pool;
            this.description = type.getName() + "." + method.getName();
        }

        @Override
        public void onApplicationEvent(ApplicationEvent event) {
            String eventType = eventType(event);
            Runnable task = () -> handle(event, eventType);
            pool.execute(ContextSnapshot.capture().wrap(task), description, eventType);
        }

        // 失败只写日志，日志不输出事件内容
        private void handle(ApplicationEvent event, String eventType) {
            try {
                processEvent(event);
            } catch (Throwable error) {
                log.error("异步事件处理失败, pool:{}, listener:{}, event:{}", pool.name(), description, eventType, error);
            }
        }

        private static String eventType(ApplicationEvent event) {
            Object payload = event instanceof PayloadApplicationEvent<?> wrapper ? wrapper.getPayload() : event;
            return payload.getClass().getName();
        }
    }
}
