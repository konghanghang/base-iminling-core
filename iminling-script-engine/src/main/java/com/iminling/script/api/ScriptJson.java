package com.iminling.script.api;

import java.util.List;
import java.util.Map;

/** JSON 转换能力。 */
public interface ScriptJson {
    String write(Object value);

    <T> T read(String text, Class<T> type);

    Map<String, Object> readMap(String text);

    List<Object> readList(String text);
}
