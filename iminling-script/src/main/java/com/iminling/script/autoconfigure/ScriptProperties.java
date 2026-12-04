package com.iminling.script.autoconfigure;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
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
    /** 按扩展点名称覆盖运行参数，名称含点号时在 YAML 中写作 "[名称]"。 */
    private Map<String, Point> points = new HashMap<>();

    /** 未设置的项沿用扩展点注解。 */
    @Getter
    @Setter
    public static class Point {
        private Duration timeout;
        private Integer maxConcurrency;
        private Integer queueCapacity;
        /** 单个隔离维度值可占用的线程比例，1 表示不限制。 */
        private double maxShare = 0.5;
    }
}
