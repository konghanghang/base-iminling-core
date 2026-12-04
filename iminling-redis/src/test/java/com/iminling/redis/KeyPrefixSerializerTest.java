package com.iminling.redis;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

class KeyPrefixSerializerTest {
    @Test
    void addsAndStripsPrefix() {
        var serializer = new KeyPrefixSerializer("app:");
        byte[] bytes = serializer.serialize("user:1");
        assertEquals("app:user:1", new String(bytes, StandardCharsets.UTF_8));
        assertEquals("user:1", serializer.deserialize(bytes));
        assertEquals("other:1", serializer.deserialize("other:1".getBytes(StandardCharsets.UTF_8)));
        assertNull(serializer.serialize(null));
        assertNull(serializer.deserialize(null));
        assertEquals("k", new KeyPrefixSerializer(null).deserialize(new KeyPrefixSerializer(null).serialize("k")));
    }
}
