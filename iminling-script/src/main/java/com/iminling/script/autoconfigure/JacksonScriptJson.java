package com.iminling.script.autoconfigure;

import com.iminling.common.json.JsonUtil;
import com.iminling.script.api.ScriptJson;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.TypeFactory;

import java.util.List;
import java.util.Map;

/** 与 JsonUtil 规则一致的 JSON 能力，使用独立的类型缓存。 */
class JacksonScriptJson implements ScriptJson {
    private final JsonMapper mapper =
            JsonUtil.getInstant()
                    .rebuild()
                    .typeFactory(TypeFactory.createDefaultInstance())
                    .build();

    @Override
    public String write(Object value) {
        return mapper.writeValueAsString(value);
    }

    @Override
    public <T> T read(String text, Class<T> type) {
        return mapper.readValue(text, type);
    }

    @Override
    public Map<String, Object> readMap(String text) {
        return mapper.readValue(text, new TypeReference<>() {});
    }

    @Override
    public List<Object> readList(String text) {
        return mapper.readValue(text, new TypeReference<>() {});
    }
}
