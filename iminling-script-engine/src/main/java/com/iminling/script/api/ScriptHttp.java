package com.iminling.script.api;

/** HTTP 能力，不跟随重定向，耗时受扩展点剩余时间限制。 */
public interface ScriptHttp {
    ScriptHttpRequest get(String url);

    ScriptHttpRequest post(String url);

    ScriptHttpRequest put(String url);

    ScriptHttpRequest delete(String url);
}
