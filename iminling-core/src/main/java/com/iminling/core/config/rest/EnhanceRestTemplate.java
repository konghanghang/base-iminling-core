package com.iminling.core.config.rest;

import com.iminling.core.config.rest.HttpTimeoutProperties.Rule;

import okhttp3.OkHttpClient;

import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 基于 OkHttp 的 RestTemplate，命中超时规则的请求使用派生客户端。 */
public class EnhanceRestTemplate extends RestTemplate {
    private final OkHttpClient client;
    private final HttpTimeoutMatcher matcher;
    private final Map<Rule, ClientHttpRequestFactory> factories = new ConcurrentHashMap<>();

    public EnhanceRestTemplate(OkHttpClient client, HttpTimeoutMatcher matcher) {
        super(new OkHttpClientHttpRequestFactory(client));
        this.client = client;
        this.matcher = matcher;
    }

    @Override
    protected ClientHttpRequest createRequest(URI url, HttpMethod method) throws IOException {
        if (matcher.isEmpty()) return super.createRequest(url, method);
        var rule = matcher.match(url.getHost(), null, method.name(), url.getPath());
        if (rule.isEmpty()) return super.createRequest(url, method);
        return factories
                .computeIfAbsent(rule.get(), this::createFactory)
                .createRequest(url, method);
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
