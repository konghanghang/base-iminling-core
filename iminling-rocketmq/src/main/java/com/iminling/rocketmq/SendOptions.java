package com.iminling.rocketmq;

import java.util.List;

/**
 * 发送选项。
 *
 * @param keys 业务键，用于在控制台按键查询消息
 * @param orderKey 顺序键，相同值的消息进入同一队列，配合 {@link ConsumeMode#ORDERLY} 使用
 * @param delayLevel 延时等级，0 表示不延时
 */
public record SendOptions(List<String> keys, String orderKey, int delayLevel) {
    public static final SendOptions NONE = new SendOptions(List.of(), null, 0);

    public SendOptions {
        keys = keys == null ? List.of() : List.copyOf(keys);
    }

    public static SendOptions keys(String... keys) {
        return NONE.withKeys(keys);
    }

    public static SendOptions orderKey(Object orderKey) {
        return NONE.withOrderKey(orderKey);
    }

    public SendOptions withKeys(String... keys) {
        return new SendOptions(List.of(keys), orderKey, delayLevel);
    }

    public SendOptions withOrderKey(Object orderKey) {
        return new SendOptions(keys, String.valueOf(orderKey), delayLevel);
    }

    public SendOptions withDelayLevel(int delayLevel) {
        return new SendOptions(keys, orderKey, delayLevel);
    }
}
