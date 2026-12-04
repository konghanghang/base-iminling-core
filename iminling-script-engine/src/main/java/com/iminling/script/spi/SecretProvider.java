package com.iminling.script.spi;

/** 按名称提供密钥真实值，引擎只会请求绑定中声明过的名称。 */
@FunctionalInterface
public interface SecretProvider {
    /** 不存在时返回 null。 */
    String get(String name);
}
