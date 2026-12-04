package com.iminling.script.autoconfigure;

import com.iminling.script.api.ScriptHttpResponse;
import com.iminling.script.spi.ScriptHttpCall;
import com.iminling.script.spi.ScriptHttpClient;

import okhttp3.*;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** 脚本专用 OkHttp 客户端；不跟随重定向，日志不包含查询参数、请求头和正文，不透传内部上下文。 */
class OkHttpScriptClient implements ScriptHttpClient {
    private static final Logger LOG = LoggerFactory.getLogger(OkHttpScriptClient.class);
    private final OkHttpClient client =
            new OkHttpClient.Builder()
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .retryOnConnectionFailure(false)
                    .build();

    @Override
    public ScriptHttpResponse execute(ScriptHttpCall call) throws IOException {
        Request.Builder request =
                new Request.Builder()
                        .url(call.getUri().toString())
                        .method(call.getMethod(), body(call));
        call.getHeaders().forEach(request::header);
        // 单次请求的时长只受扩展点剩余时间限制
        OkHttpClient current =
                client.newBuilder()
                        .callTimeout(call.getTimeout())
                        .connectTimeout(call.getTimeout())
                        .readTimeout(call.getTimeout())
                        .writeTimeout(call.getTimeout())
                        .build();
        long start = System.nanoTime();
        String result = "IO_ERROR";
        try (Response response = current.newCall(request.build()).execute()) {
            result = String.valueOf(response.code());
            Map<String, String> headers = new HashMap<>();
            response.headers().names().forEach(name -> headers.put(name, response.header(name)));
            return new ScriptHttpResponse(response.code(), headers, response.body().string());
        } finally {
            LOG.info(
                    "脚本HTTP请求, {} {}{}, 结果:{}, 耗时:{}毫秒",
                    call.getMethod(),
                    call.getUri().getHost(),
                    call.getUri().getPath(),
                    result,
                    (System.nanoTime() - start) / 1_000_000);
        }
    }

    // 以字节创建请求体，避免 OkHttp 改写 Content-Type
    private static RequestBody body(ScriptHttpCall call) {
        if (call.getBody() != null)
            return RequestBody.create(
                    call.getBody().getBytes(StandardCharsets.UTF_8),
                    MediaType.parse(call.getContentType()));
        boolean required = call.getMethod().equals("POST") || call.getMethod().equals("PUT");
        return required ? RequestBody.create(new byte[0], null) : null;
    }
}
