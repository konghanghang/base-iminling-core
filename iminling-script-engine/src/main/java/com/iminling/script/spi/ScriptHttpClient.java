package com.iminling.script.spi;

import com.iminling.script.api.ScriptHttpResponse;

import java.io.IOException;

/** HTTP 能力的底层实现；不得跟随重定向，否则会绕过主机限制。 */
@FunctionalInterface
public interface ScriptHttpClient {
    ScriptHttpResponse execute(ScriptHttpCall call) throws IOException;
}
