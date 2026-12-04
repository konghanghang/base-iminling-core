package com.iminling.script.spi;

import com.iminling.script.api.ScriptJson;

/** 创建脚本使用的 JSON 能力，每加载一个脚本版本调用一次。 */
@FunctionalInterface
public interface ScriptJsonFactory {
    /** 返回不与其他脚本共享类型缓存的新实例，否则已淘汰的脚本类无法回收。 */
    ScriptJson create();
}
