package com.iminling.script.autoconfigure;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.HashMap;
import java.util.Map;

/** 脚本引擎配置。 */
@Getter
@Setter
@ConfigurationProperties("app.script")
public class ScriptProperties {
    /** 脚本目录，支持 classpath: 前缀或本地路径；仅用于开发、测试，业务提供存储 Bean 时不生效。 */
    private String location;
    /** 编译结果缓存数量。 */
    private int classCacheSize = 500;
    /** 绑定缓存数量，包含没有绑定的范围。 */
    private int bindingCacheSize = 10_000;
    /** 默认密钥来源；业务提供 SecretProvider Bean 时不生效。 */
    private Map<String, String> secrets = new HashMap<>();
}
