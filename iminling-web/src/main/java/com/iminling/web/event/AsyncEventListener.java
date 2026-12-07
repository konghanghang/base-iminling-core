package com.iminling.web.event;

import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.AliasFor;

import java.lang.annotation.*;

/**
 * 在指定线程池中异步处理事件，执行前恢复发布方的 ContextHolder 上下文。
 *
 * <p>事件发布后立即提交执行，不等待事务提交；队列满时按线程池配置丢弃或由发布方线程执行。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@EventListener
public @interface AsyncEventListener {
    /** 线程池名称，对应 app.event.pools 下的配置。 */
    String pool() default EventPools.DEFAULT;

    @AliasFor(annotation = EventListener.class, attribute = "classes")
    Class<?>[] value() default {};

    @AliasFor(annotation = EventListener.class, attribute = "classes")
    Class<?>[] classes() default {};

    /** SpEL 条件，在线程池中求值。 */
    @AliasFor(annotation = EventListener.class, attribute = "condition")
    String condition() default "";
}
