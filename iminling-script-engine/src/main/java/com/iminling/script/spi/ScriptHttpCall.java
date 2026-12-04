package com.iminling.script.spi;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

/** 已通过主机检查的 HTTP 请求。 */
public final class ScriptHttpCall {
    private final String method;
    private final URI uri;
    private final Map<String, String> headers;
    private final String contentType;
    private final String body;
    private final Duration timeout;

    public ScriptHttpCall(
            String method,
            URI uri,
            Map<String, String> headers,
            String contentType,
            String body,
            Duration timeout) {
        this.method = method;
        this.uri = uri;
        this.headers = Map.copyOf(headers);
        this.contentType = contentType;
        this.body = body;
        this.timeout = timeout;
    }

    public String getMethod() {
        return method;
    }

    public URI getUri() {
        return uri;
    }

    public Map<String, String> getHeaders() {
        return headers;
    }

    /** 没有请求体时为 null。 */
    public String getContentType() {
        return contentType;
    }

    public String getBody() {
        return body;
    }

    /** 整个调用的时长上限。 */
    public Duration getTimeout() {
        return timeout;
    }
}
