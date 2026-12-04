package com.iminling.core.config.rest;

import com.iminling.core.config.rest.HttpTimeoutProperties.Rule;

import okhttp3.OkHttpClient;

import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;

import java.io.IOException;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 命中超时规则的请求使用派生 OkHttp 客户端，其余使用基础客户端；作为 RestTemplate 的请求工厂，业务拦截器对所有请求生效。
 */
public class TimeoutRuleRequestFactory implements ClientHttpRequestFactory {
    private final OkHttpClient client;
    private final HttpTimeoutMatcher matcher;
    private final ClientHttpRequestFactory base;
    private final Map<Rule, ClientHttpRequestFactory> factories = new ConcurrentHashMap<>();

    public TimeoutRuleRequestFactory(OkHttpClient client, HttpTimeoutMatcher matcher) {
        this.client = client;
        this.matcher = matcher;
        this.base = new OkHttpClientHttpRequestFactory(client);
    }

    @Override
    public ClientHttpRequest createRequest(URI uri, HttpMethod method) throws IOException {
        if (matcher.isEmpty()) return base.createRequest(uri, method);
        return matcher.match(uri.getHost(), null, method.name(), uri.getPath())
                .map(rule -> factories.computeIfAbsent(rule, this::createFactory))
                .orElse(base)
                .createRequest(uri, method);
    }

    // 派生客户端共享连接池与拦截器，只覆盖规则声明的超时
    private ClientHttpRequestFactory createFactory(Rule rule) {
        var builder = client.newBuilder();
        if (rule.getConnect() != null) builder.connectTimeout(rule.getConnect());
        if (rule.getRead() != null) builder.readTimeout(rule.getRead());
        if (rule.getWrite() != null) builder.writeTimeout(rule.getWrite());
        return new OkHttpClientHttpRequestFactory(builder.build());
    }
}
