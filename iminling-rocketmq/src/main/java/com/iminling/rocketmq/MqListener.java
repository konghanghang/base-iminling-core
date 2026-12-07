package com.iminling.rocketmq;

import java.lang.annotation.*;

/**
 * 标记消费消息的方法。
 *
 * <p>方法参数为消息内容，可额外声明一个 {@code MessageExt} 获取消息 ID、keys 等信息。内容类型为
 * String 或 byte[] 时直接取消息体，其他类型按 JSON 解析。方法抛出异常视为消费失败。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface MqListener {
    String topic();

    /** 消费的标签，* 表示该主题下其他方法未声明的标签。 */
    String tag() default "*";

    /** 消费组，默认为“服务名-主题”；同组方法必须使用相同的消费方式。 */
    String group() default "";

    ConsumeMode mode() default ConsumeMode.CLUSTERING;
}
