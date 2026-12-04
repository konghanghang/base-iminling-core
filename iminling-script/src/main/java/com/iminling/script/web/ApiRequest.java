package com.iminling.script.web;

import java.util.*;

/** 客户发送的原始请求。 */
public final class ApiRequest {
    private final String method;
    private final String api;
    private final String path;
    private final String appKey;
    private final String customer;
    private final Map<String, String> headers;
    private final Map<String, List<String>> query;
    private final String body;

    ApiRequest(
            String method,
            String api,
            String path,
            String appKey,
            String customer,
            Map<String, String> headers,
            Map<String, List<String>> query,
            String body) {
        this.method = method;
        this.api = api;
        this.path = path;
        this.appKey = appKey;
        this.customer = customer;
        Map<String, String> copy = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        copy.putAll(headers);
        this.headers = Collections.unmodifiableMap(copy);
        this.query = Collections.unmodifiableMap(new LinkedHashMap<>(query));
        this.body = body;
    }

    public String getMethod() {
        return method;
    }

    /** 接口标识，例如 POST /v1/task/{id}。 */
    public String getApi() {
        return api;
    }

    /** 实际请求路径，不含 query。 */
    public String getPath() {
        return path;
    }

    public String getAppKey() {
        return appKey;
    }

    public String getCustomer() {
        return customer;
    }

    /** 名称不区分大小写，不存在时返回 null。 */
    public String header(String name) {
        return headers.get(name);
    }

    /** 返回第一个值，不存在时返回 null。 */
    public String query(String name) {
        List<String> values = query.get(name);
        return values == null ? null : values.get(0);
    }

    /** 已解码的全部查询参数，不可修改。 */
    public Map<String, List<String>> getQuery() {
        return query;
    }

    /** 原始请求体，没有时为空字符串。 */
    public String getBody() {
        return body;
    }
}
