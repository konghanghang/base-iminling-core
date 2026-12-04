package com.iminling.script.api;

import java.util.Map;

/** 待发送的请求。 */
public interface ScriptHttpRequest {
    ScriptHttpRequest header(String name, String value);

    /** 追加查询参数，名称和值自动编码。 */
    ScriptHttpRequest query(String name, Object value);

    /** 以 JSON 作为请求体，字符串原样发送。 */
    ScriptHttpRequest json(Object body);

    ScriptHttpRequest form(Map<String, ?> fields);

    ScriptHttpRequest body(String contentType, String body);

    /** 网络异常时的重试次数，默认 0；仅用于可重复执行的接口。 */
    ScriptHttpRequest retry(int times);

    /** 发送请求，非 2xx 状态不抛出异常。 */
    ScriptHttpResponse send();
}
