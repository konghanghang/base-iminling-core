package com.iminling.script.engine;

import com.iminling.script.api.ScriptJson;
import com.iminling.script.spi.ScriptArtifact;
import com.iminling.script.spi.ScriptBinding;

/**
 * 一个绑定当前可执行的版本。
 *
 * @param json 每个版本独立创建，避免 JSON 库的类型缓存长期引用已淘汰的脚本类
 */
record LoadedScript(
        ScriptBinding binding,
        ScriptArtifact artifact,
        CompiledScript compiled,
        ScriptJson json,
        String cachePrefix) {}
