package com.iminling.redis;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Redis 扩展配置。 */
@Getter
@Setter
@ConfigurationProperties("app.redis")
public class RedisExtensionProperties {
    /** RedisTemplate / StringRedisTemplate 的 key 前缀，未配置时不加前缀。 */
    private String keyPrefix;
}
