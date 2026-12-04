package com.iminling.script.spi;

/** 脚本制品存储。 */
@FunctionalInterface
public interface ArtifactSource {
    /** 不存在时返回 null，读取失败抛出异常。 */
    ScriptArtifact get(String name, String version) throws Exception;
}
