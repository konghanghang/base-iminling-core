package com.iminling.core.config.rest;

import okhttp3.OkHttpClient;

import org.springframework.web.client.RestTemplate;

/** 基于 OkHttp 的 RestTemplate，按 {@link HttpTimeoutMatcher} 规则覆盖单次请求的超时。 */
public class EnhanceRestTemplate extends RestTemplate {
    public EnhanceRestTemplate(OkHttpClient client, HttpTimeoutMatcher matcher) {
        super(new TimeoutRuleRequestFactory(client, matcher));
    }
}
