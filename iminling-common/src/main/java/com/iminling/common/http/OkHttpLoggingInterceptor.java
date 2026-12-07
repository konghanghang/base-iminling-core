package com.iminling.common.http;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

import okio.Buffer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 记录出站请求和响应。请求体、响应体默认各保留 {@link #DEFAULT_MAX_BODY_LENGTH} 个字符，在 {@link HttpLog#full} 中的调用完整记录；
 * Authorization 等头以掩码输出。
 */
public class OkHttpLoggingInterceptor implements Interceptor {
    public static final int DEFAULT_MAX_BODY_LENGTH = 2000;
    private static final String MASK = "******";
    private static final Logger LOG = LoggerFactory.getLogger(OkHttpLoggingInterceptor.class);
    private Set<String> ignoreHeaders =
            Set.of(
                    "user-agent",
                    "cookie",
                    "accept",
                    "sec-fetch-dest",
                    "accept-language",
                    "cache-control",
                    "sec-fetch-mode",
                    "connection",
                    "accept-encoding",
                    "upgrade-insecure-requests",
                    "sec-fetch-site",
                    "sec-fetch-user");

    private Set<String> maskHeaders = Set.of("authorization");
    private int maxBodyLength = DEFAULT_MAX_BODY_LENGTH;

    public Set<String> getIgnoreHeaders() {
        return ignoreHeaders;
    }

    public void setIgnoreHeaders(Set<String> headers) {
        ignoreHeaders = headers;
    }

    /** 以掩码输出的头，不区分大小写。 */
    public void setMaskHeaders(Collection<String> headers) {
        maskHeaders = headers.stream().map(header -> header.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
    }

    /** 请求体、响应体各自保留的最大字符数。 */
    public void setMaxBodyLength(int length) {
        if (length < 0) throw new IllegalArgumentException("maxBodyLength 不能小于 0");
        maxBodyLength = length;
    }

    private Map<String, List<String>> filtered(Map<String, List<String>> headers) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        headers.forEach(
                (key, value) -> {
                    String name = key.toLowerCase(Locale.ROOT);
                    if (ignoreHeaders.contains(name)) return;
                    result.put(key, maskHeaders.contains(name) ? List.of(MASK) : value);
                });
        return result;
    }

    private String truncate(String body, boolean full) {
        return body == null || full || body.length() <= maxBodyLength
                ? body
                : body.substring(0, maxBodyLength) + "...(truncated)";
    }

    @Override
    public Response intercept(Chain chain) throws IOException {
        long start = System.currentTimeMillis();
        boolean full = HttpLog.isFull();
        Request request = chain.request();
        String body = null;
        if (request.body() != null && !request.body().isDuplex() && !request.body().isOneShot()) {
            Buffer buffer = new Buffer();
            request.body().writeTo(buffer);
            body = truncate(buffer.readUtf8().replace("\n", ""), full);
        }
        LOG.info(
                "OKHTTP_0, url:{}, method:{}, body:{}, headers:{}",
                request.url(),
                request.method(),
                body,
                filtered(request.headers().toMultimap()));
        Response response = null;
        IOException error = null;
        try {
            response = chain.proceed(request);
            return response;
        } catch (IOException e) {
            error = e;
            throw e;
        } finally {
            String result = null;
            // 截断时只预读所需字节，避免把大响应整个读入内存
            if (response != null && response.body() != null) {
                long limit = full ? Long.MAX_VALUE : (long) maxBodyLength * 4 + 4;
                String text = response.peekBody(limit).string().replace("\n", "");
                result = full ? text : truncate(text, false);
            }
            LOG.info(
                    "OKHTTP_1, url:{}, method:{}, status:{}, times:{}, response:{}, error:{},"
                            + " headers:{}",
                    request.url(),
                    request.method(),
                    response == null ? null : response.code(),
                    System.currentTimeMillis() - start,
                    result,
                    error == null ? null : error.getMessage(),
                    response == null ? null : filtered(response.headers().toMultimap()));
        }
    }
}
