package com.iminling.script.api;

import java.util.*;

/** HTTP 响应。 */
public final class ScriptHttpResponse {
    private final int status;
    private final Map<String, String> headers;
    private final String body;

    public ScriptHttpResponse(int status, Map<String, String> headers, String body) {
        this.status = status;
        Map<String, String> copy = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        copy.putAll(headers);
        this.headers = Collections.unmodifiableMap(copy);
        this.body = body;
    }

    public int getStatus() {
        return status;
    }

    public boolean isSuccessful() {
        return status >= 200 && status < 300;
    }

    /** 名称不区分大小写，不存在时返回 null。 */
    public String header(String name) {
        return headers.get(name);
    }

    public String getBody() {
        return body;
    }
}
