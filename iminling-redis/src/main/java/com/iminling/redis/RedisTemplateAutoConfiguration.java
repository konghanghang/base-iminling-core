package com.iminling.redis;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializer;

import tools.jackson.databind.json.JsonMapper;

/** JSON 值序列化的 RedisTemplate 与可选 key 前缀，先于 Spring Boot 与 Redisson starter 的默认模板注册。 */
@AutoConfiguration(
        before = DataRedisAutoConfiguration.class,
        beforeName = {
            "org.redisson.spring.starter.RedissonAutoConfigurationV2",
            "org.redisson.spring.starter.RedissonAutoConfigurationV4"
        })
@ConditionalOnClass(RedisTemplate.class)
@EnableConfigurationProperties(RedisExtensionProperties.class)
public class RedisTemplateAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(name = "redisTemplate")
    public RedisTemplate<String, Object> redisTemplate(
            RedisConnectionFactory factory, RedisExtensionProperties properties) {
        // 不启用多态类型信息，读出的值为 Map、List、字符串或数值
        var values = new JacksonJsonRedisSerializer<>(JsonMapper.builder().build(), Object.class);
        var template = new RedisTemplate<String, Object>();
        template.setConnectionFactory(factory);
        template.setKeySerializer(new KeyPrefixSerializer(properties.getKeyPrefix()));
        template.setValueSerializer(values);
        template.setHashKeySerializer(RedisSerializer.string());
        template.setHashValueSerializer(values);
        return template;
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "app.redis", name = "key-prefix")
    public StringRedisTemplate stringRedisTemplate(
            RedisConnectionFactory factory, RedisExtensionProperties properties) {
        var template = new StringRedisTemplate(factory);
        template.setKeySerializer(new KeyPrefixSerializer(properties.getKeyPrefix()));
        return template;
    }
}
