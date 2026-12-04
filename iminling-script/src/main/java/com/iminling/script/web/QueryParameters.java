package com.iminling.script.web;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 查询参数与表单编码转换；不使用 getParameter，避免容器提前读取请求体。 */
final class QueryParameters {
    private QueryParameters() {}

    /**
     * @throws IllegalArgumentException 百分号编码不合法
     */
    static Map<String, List<String>> parse(String text) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        if (text == null || text.isEmpty()) return result;
        for (String pair : text.split("&")) {
            if (pair.isEmpty()) continue;
            int index = pair.indexOf('=');
            String name = decode(index < 0 ? pair : pair.substring(0, index));
            String value = index < 0 ? "" : decode(pair.substring(index + 1));
            result.computeIfAbsent(name, key -> new ArrayList<>()).add(value);
        }
        return result;
    }

    static String format(Map<String, ?> values) {
        StringJoiner result = new StringJoiner("&");
        values.forEach(
                (name, value) -> {
                    Collection<?> items =
                            value instanceof Collection<?> collection
                                    ? collection
                                    : Collections.singletonList(value);
                    for (Object item : items)
                        if (item != null)
                            result.add(encode(name) + "=" + encode(String.valueOf(item)));
                });
        return result.toString();
    }

    private static String decode(String text) {
        return URLDecoder.decode(text, StandardCharsets.UTF_8);
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }
}
