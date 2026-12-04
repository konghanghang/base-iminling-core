package com.iminling.redis;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;

import java.nio.charset.StandardCharsets;
import java.util.Map;

class RedisTemplateAutoConfigurationTest {
    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withConfiguration(
                            AutoConfigurations.of(
                                    RedisTemplateAutoConfiguration.class,
                                    DataRedisAutoConfiguration.class));

    @Test
    void registersJsonTemplateAndPrefixedStringTemplate() {
        runner.withPropertyValues("app.redis.key-prefix=app:")
                .run(
                        context -> {
                            @SuppressWarnings("unchecked")
                            RedisTemplate<String, Object> template =
                                    context.getBean("redisTemplate", RedisTemplate.class);
                            assertInstanceOf(KeyPrefixSerializer.class, template.getKeySerializer());
                            var values = template.getValueSerializer();
                            assertInstanceOf(JacksonJsonRedisSerializer.class, values);
                            @SuppressWarnings("unchecked")
                            var json = (JacksonJsonRedisSerializer<Object>) values;
                            byte[] bytes = json.serialize(Map.of("id", 9007199254740993L));
                            assertEquals(
                                    "{\"id\":9007199254740993}",
                                    new String(bytes, StandardCharsets.UTF_8));
                            assertEquals(Map.of("id", 9007199254740993L), json.deserialize(bytes));

                            var strings = context.getBean(StringRedisTemplate.class);
                            assertEquals(
                                    "app:k",
                                    new String(
                                            ((KeyPrefixSerializer) strings.getKeySerializer())
                                                    .serialize("k"),
                                            StandardCharsets.UTF_8));
                        });
    }

    @Test
    void keepsBootStringTemplateWithoutPrefix() {
        runner.run(
                context -> {
                    var strings = context.getBean(StringRedisTemplate.class);
                    assertFalse(strings.getKeySerializer() instanceof KeyPrefixSerializer);
                    var template = context.getBean("redisTemplate", RedisTemplate.class);
                    assertEquals(
                            "k",
                            new String(
                                    ((KeyPrefixSerializer) template.getKeySerializer()).serialize("k"),
                                    StandardCharsets.UTF_8));
                });
    }
}
