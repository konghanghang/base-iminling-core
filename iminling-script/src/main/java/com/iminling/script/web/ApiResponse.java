package com.iminling.script.web;

/** 接口生成的原始响应。 */
public final class ApiResponse {
    private final ApiRequest request;
    private final int status;
    private final String body;

    ApiResponse(ApiRequest request, int status, String body) {
        this.request = request;
        this.status = status;
        this.body = body;
    }

    /** 客户发送的原始请求，不是脚本改写后的请求。 */
    public ApiRequest getRequest() {
        return request;
    }

    public int getStatus() {
        return status;
    }

    public String getBody() {
        return body;
    }
}
