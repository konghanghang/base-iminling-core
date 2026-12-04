package com.iminling.core.config.rest;

import static org.junit.jupiter.api.Assertions.*;

import com.iminling.common.http.OkHttpUtils;
import com.iminling.core.config.feign.client.CustomizeFeignClient;
import com.sun.net.httpserver.HttpServer;

import feign.Feign;
import feign.RequestLine;
import feign.Target;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

class HttpTimeoutRuleTest {
    private HttpServer server;
    private String url;

    interface SlowApi {
        @RequestLine("GET /slow")
        String slow();
    }

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        server.createContext(
                "/slow",
                exchange -> {
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        server.start();
        url = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void matchesFirstRuleByHostServiceMethodAndPath() {
        var properties = properties(rule(null, "order", "/api/**", "GET"), rule("a.com", null, null, null));
        var matcher = new HttpTimeoutMatcher(properties);
        assertTrue(matcher.match("x", "ORDER", "get", "/API/items").isPresent());
        assertTrue(matcher.match("x", "order", "POST", "/api/items").isEmpty());
        assertTrue(matcher.match("x", null, "GET", "/api/items").isEmpty());
        assertTrue(matcher.match("a.com", null, "POST", "/any").isPresent());

        properties.setEnabled(false);
        assertTrue(new HttpTimeoutMatcher(properties).isEmpty());
    }

    @Test
    void restTemplateAppliesMatchedReadTimeoutOnly() {
        var template =
                new EnhanceRestTemplate(
                        OkHttpUtils.okHttpClientBuilder().build(),
                        new HttpTimeoutMatcher(properties(rule("127.0.0.1", null, "/slow", "GET"))));
        var error =
                assertThrows(
                        ResourceAccessException.class,
                        () -> template.getForObject(url + "/slow", String.class));
        assertInstanceOf(SocketTimeoutException.class, error.getCause());

        var intercepted = new java.util.concurrent.atomic.AtomicInteger();
        template.getInterceptors()
                .add(
                        (request, body, execution) -> {
                            intercepted.incrementAndGet();
                            return execution.execute(request, body);
                        });
        assertThrows(
                ResourceAccessException.class,
                () -> template.getForObject(url + "/slow", String.class));
        assertEquals(1, intercepted.get());

        var other =
                new EnhanceRestTemplate(
                        OkHttpUtils.okHttpClientBuilder().build(),
                        new HttpTimeoutMatcher(properties(rule("other", null, "/slow", "GET"))));
        assertEquals("ok", other.getForObject(url + "/slow", String.class));
    }

    @Test
    void feignClientAppliesRuleByClientName() {
        var matcher = new HttpTimeoutMatcher(properties(rule(null, "slow-svc", "/slow", null)));
        var client = new CustomizeFeignClient(OkHttpUtils.okHttpClientBuilder().build(), matcher);
        SlowApi matched =
                Feign.builder()
                        .client(client)
                        .target(new Target.HardCodedTarget<>(SlowApi.class, "slow-svc", url));
        assertThrows(feign.RetryableException.class, matched::slow);

        SlowApi unmatched =
                Feign.builder()
                        .client(client)
                        .target(new Target.HardCodedTarget<>(SlowApi.class, "other-svc", url));
        assertEquals("ok", unmatched.slow());
    }

    private static HttpTimeoutProperties properties(HttpTimeoutProperties.Rule... rules) {
        var properties = new HttpTimeoutProperties();
        properties.setEnabled(true);
        properties.getRules().addAll(java.util.List.of(rules));
        return properties;
    }

    private static HttpTimeoutProperties.Rule rule(
            String host, String service, String path, String method) {
        var rule = new HttpTimeoutProperties.Rule();
        rule.setHost(host);
        rule.setService(service);
        rule.setPath(path);
        rule.setMethod(method);
        rule.setRead(Duration.ofMillis(100));
        return rule;
    }
}
