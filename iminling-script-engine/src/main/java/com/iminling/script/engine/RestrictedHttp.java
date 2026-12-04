package com.iminling.script.engine;

import com.iminling.script.api.*;
import com.iminling.script.spi.ScriptHttpCall;
import com.iminling.script.spi.ScriptHttpClient;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.function.Supplier;

/** 限制目标主机，并以扩展点剩余时间作为请求时长上限。 */
final class RestrictedHttp implements ScriptHttp {
    private final ScriptHttpClient client;
    private final Set<String> allowedHosts;
    private final Supplier<ScriptJson> json;
    private final long deadline;

    RestrictedHttp(
            ScriptHttpClient client,
            Set<String> allowedHosts,
            Supplier<ScriptJson> json,
            long deadline) {
        this.client = client;
        this.allowedHosts = allowedHosts;
        this.json = json;
        this.deadline = deadline;
    }

    @Override
    public ScriptHttpRequest get(String url) {
        return new Request("GET", url);
    }

    @Override
    public ScriptHttpRequest post(String url) {
        return new Request("POST", url);
    }

    @Override
    public ScriptHttpRequest put(String url) {
        return new Request("PUT", url);
    }

    @Override
    public ScriptHttpRequest delete(String url) {
        return new Request("DELETE", url);
    }

    private static String encode(Object value) {
        return URLEncoder.encode(String.valueOf(value), StandardCharsets.UTF_8);
    }

    private final class Request implements ScriptHttpRequest {
        private final String method;
        private final String url;
        private final Map<String, String> headers = new LinkedHashMap<>();
        private final StringJoiner query = new StringJoiner("&");
        private String contentType;
        private String body;
        private int retries;

        private Request(String method, String url) {
            this.method = method;
            this.url = url;
        }

        @Override
        public ScriptHttpRequest header(String name, String value) {
            // 允许覆盖 Host 会让同一网关后的其他站点绕过主机限制
            if (name.equalsIgnoreCase("Host"))
                throw new IllegalArgumentException("不允许设置请求头 Host");
            // 提前校验，底层客户端的异常消息会带出请求头的值
            if (!name.matches("[!-9;-~]+") || !value.matches("[\\t -~]*"))
                throw new IllegalArgumentException("请求头包含非法字符: " + name);
            headers.put(name, value);
            return this;
        }

        @Override
        public ScriptHttpRequest query(String name, Object value) {
            query.add(encode(name) + "=" + encode(value));
            return this;
        }

        @Override
        public ScriptHttpRequest json(Object value) {
            String text =
                    value instanceof CharSequence ? value.toString() : json.get().write(value);
            return body("application/json; charset=utf-8", text);
        }

        @Override
        public ScriptHttpRequest form(Map<String, ?> fields) {
            StringJoiner text = new StringJoiner("&");
            fields.forEach((name, value) -> text.add(encode(name) + "=" + encode(value)));
            return body("application/x-www-form-urlencoded", text.toString());
        }

        @Override
        public ScriptHttpRequest body(String contentType, String body) {
            this.contentType = Objects.requireNonNull(contentType, "contentType");
            this.body = Objects.requireNonNull(body, "body");
            return this;
        }

        @Override
        public ScriptHttpRequest retry(int times) {
            if (times < 0) throw new IllegalArgumentException("重试次数不能小于 0");
            this.retries = times;
            return this;
        }

        @Override
        public ScriptHttpResponse send() {
            URI uri = uri();
            for (int attempt = 0; ; attempt++) {
                Duration remaining = Duration.ofNanos(deadline - System.nanoTime());
                // HTTP 客户端按毫秒计时，0 表示不限时
                if (remaining.toMillis() <= 0)
                    throw new IllegalStateException("扩展点已超时，不再发送 HTTP 请求");
                try {
                    return client.execute(
                            new ScriptHttpCall(method, uri, headers, contentType, body, remaining));
                } catch (IOException error) {
                    if (attempt >= retries || Thread.currentThread().isInterrupted())
                        throw new UncheckedIOException(error);
                }
            }
        }

        // 地址可能包含密钥，异常中不保留原文
        private URI parse(String target) {
            try {
                return new URI(target);
            } catch (URISyntaxException error) {
                throw new IllegalArgumentException("请求地址格式不合法: " + error.getReason());
            }
        }

        private URI uri() {
            String target = url;
            if (query.length() > 0) target += (url.contains("?") ? "&" : "?") + query;
            URI uri = parse(target);
            String scheme = uri.getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                throw new IllegalArgumentException("只支持 http 和 https 地址");
            String host = uri.getHost();
            if (host == null || !allowedHosts.contains(host.toLowerCase(Locale.ROOT)))
                throw new IllegalStateException("绑定未允许访问主机 " + host);
            return uri;
        }
    }
}
