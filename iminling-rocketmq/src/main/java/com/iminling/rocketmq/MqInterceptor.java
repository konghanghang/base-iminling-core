package com.iminling.rocketmq;

import org.apache.rocketmq.common.message.Message;
import org.apache.rocketmq.common.message.MessageExt;

/** 收发消息的扩展点，按 Bean 顺序执行。 */
public interface MqInterceptor {
    /** 发送前调用，可写入消息属性；抛出异常时不发送。 */
    default void beforeSend(Message message) {}

    /** 消费前调用；抛出异常视为消费失败。 */
    default void beforeConsume(MessageExt message) {}

    /** 消费结束后调用，成功时 error 为 null；抛出的异常只写日志。 */
    default void afterConsume(MessageExt message, Throwable error) {}
}
