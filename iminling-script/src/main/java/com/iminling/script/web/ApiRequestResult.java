package com.iminling.script.web;

import java.util.Map;

/** 请求处理结果，必须说明是否已验签，或者拒绝请求。 */
public final class ApiRequestResult {
    private final boolean verified;
    private final Integer rejectStatus;
    private final String body;
    private Map<String, ?> query;

    private ApiRequestResult(boolean verified, Integer rejectStatus, String body) {
        this.verified = verified;
        this.rejectStatus = rejectStatus;
        this.body = body;
    }

    /**
     * 脚本已完成验签，业务默认验签可以跳过。
     *
     * @param body 交给接口的 JSON，null 表示使用原请求体
     */
    public static ApiRequestResult verified(String body) {
        return new ApiRequestResult(true, null, body);
    }

    /**
     * 仍由业务默认流程验签。
     *
     * @param body 交给接口的 JSON，null 表示使用原请求体
     */
    public static ApiRequestResult useDefaultVerification(String body) {
        return new ApiRequestResult(false, null, body);
    }

    /** 拒绝请求，直接以 JSON 返回指定状态码和内容。 */
    public static ApiRequestResult reject(int status, String body) {
        if (status < 200 || status > 599) throw new IllegalArgumentException("状态码不合法: " + status);
        return new ApiRequestResult(false, status, body == null ? "" : body);
    }

    /** 替换全部查询参数，值可以是集合；不调用时保留原参数。 */
    public ApiRequestResult withQuery(Map<String, ?> query) {
        this.query = query;
        return this;
    }

    boolean isVerified() {
        return verified;
    }

    Integer getRejectStatus() {
        return rejectStatus;
    }

    String getBody() {
        return body;
    }

    Map<String, ?> getQuery() {
        return query;
    }
}
