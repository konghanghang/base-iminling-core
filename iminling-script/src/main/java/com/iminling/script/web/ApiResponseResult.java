package com.iminling.script.web;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** 响应处理结果。 */
public final class ApiResponseResult {
    private final String body;
    private final Map<String, String> headers = new LinkedHashMap<>();
    private Integer status;
    private String contentType;

    private ApiResponseResult(String body) {
        this.body = body;
    }

    /** 原样返回接口响应。 */
    public static ApiResponseResult unchanged() {
        return new ApiResponseResult(null);
    }

    public static ApiResponseResult of(String body) {
        return new ApiResponseResult(Objects.requireNonNull(body, "body"));
    }

    /** 不调用时保留原状态码。 */
    public ApiResponseResult withStatus(int status) {
        if (status < 200 || status > 599) throw new IllegalArgumentException("状态码不合法: " + status);
        this.status = status;
        return this;
    }

    /** 不调用时保留原类型，正文固定以 UTF-8 输出。 */
    public ApiResponseResult withContentType(String contentType) {
        this.contentType = contentType;
        return this;
    }

    public ApiResponseResult withHeader(String name, String value) {
        headers.put(name, value);
        return this;
    }

    String getBody() {
        return body;
    }

    Integer getStatus() {
        return status;
    }

    String getContentType() {
        return contentType;
    }

    Map<String, String> getHeaders() {
        return headers;
    }
}
