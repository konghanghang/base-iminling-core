package com.iminling.rocketmq;

import com.iminling.common.json.JsonUtil;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;

/** 消息体与对象的转换：String 与 byte[] 原样传输，其他类型使用 JSON。 */
final class MqPayloads {
    private MqPayloads() {}

    static byte[] write(Object payload) {
        if (payload instanceof byte[] bytes) return bytes;
        if (payload instanceof String text) return text.getBytes(StandardCharsets.UTF_8);
        return JsonUtil.getInstant().writeValueAsBytes(payload);
    }

    // 解析失败直接抛出，交由消费重试，不把 null 交给业务方法
    static Object read(byte[] body, Type type) {
        if (type == byte[].class) return body;
        if (type == String.class) return new String(body, StandardCharsets.UTF_8);
        var mapper = JsonUtil.getInstant();
        return mapper.readValue(body, mapper.constructType(type));
    }
}
