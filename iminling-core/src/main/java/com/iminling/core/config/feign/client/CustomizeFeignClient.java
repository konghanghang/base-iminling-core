package com.iminling.core.config.feign.client;

import com.iminling.core.config.rest.HttpTimeoutMatcher;

import feign.Client;
import feign.Request;
import feign.Response;

import okhttp3.OkHttpClient;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;

/** Uses Feign's supported OkHttp adapter for request bodies, timeouts and streaming responses. */
public class CustomizeFeignClient implements Client {
    private final feign.okhttp.OkHttpClient delegate;
    private final HttpTimeoutMatcher matcher;

    public CustomizeFeignClient(OkHttpClient client, HttpTimeoutMatcher matcher) {
        delegate = new feign.okhttp.OkHttpClient(client);
        this.matcher = matcher;
    }

    @Override
    public Response execute(Request request, Request.Options options) throws IOException {
        return delegate.execute(request, matcher.isEmpty() ? options : options(request, options));
    }

    // 按 Feign 客户端名称与请求路径匹配超时规则，未命中沿用原 Options
    private Request.Options options(Request request, Request.Options options) {
        var template = request.requestTemplate();
        String service =
                template == null || template.feignTarget() == null
                        ? null
                        : template.feignTarget().name();
        URI uri = URI.create(request.url());
        return matcher.match(uri.getHost(), service, request.httpMethod().name(), uri.getPath())
                .map(
                        rule ->
                                new Request.Options(
                                        rule.getConnect() == null
                                                ? Duration.of(
                                                        options.connectTimeout(),
                                                        options.connectTimeoutUnit().toChronoUnit())
                                                : rule.getConnect(),
                                        rule.getRead() == null
                                                ? Duration.of(
                                                        options.readTimeout(),
                                                        options.readTimeoutUnit().toChronoUnit())
                                                : rule.getRead(),
                                        options.isFollowRedirects()))
                .orElse(options);
    }
}
