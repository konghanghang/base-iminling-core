package com.iminling.redis;

import org.springframework.data.redis.serializer.RedisSerializer;

import java.nio.charset.StandardCharsets;

/** 写入时为 key 加前缀，读出时去掉前缀；不带该前缀的 key 原样返回。 */
public class KeyPrefixSerializer implements RedisSerializer<String> {
    private final String prefix;

    public KeyPrefixSerializer(String prefix) {
        this.prefix = prefix == null ? "" : prefix;
    }

    @Override
    public byte[] serialize(String value) {
        return value == null ? null : (prefix + value).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String deserialize(byte[] bytes) {
        if (bytes == null) return null;
        String value = new String(bytes, StandardCharsets.UTF_8);
        return value.startsWith(prefix) ? value.substring(prefix.length()) : value;
    }

    @Override
    public Class<?> getTargetType() {
        return String.class;
    }
}
