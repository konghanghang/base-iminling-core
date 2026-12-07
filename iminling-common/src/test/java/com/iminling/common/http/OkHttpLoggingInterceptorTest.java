package com.iminling.common.http;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import com.sun.net.httpserver.HttpServer;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

class OkHttpLoggingInterceptorTest {
    private static final String LONG = "x".repeat(5000);

    private HttpServer server;
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(OkHttpLoggingInterceptor.class);

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/echo",
                exchange -> {
                    byte[] body = LONG.getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        server.start();
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void stop() {
        logger.detachAppender(logs);
        server.stop(0);
    }

    private String call(OkHttpClient client) throws Exception {
        var request =
                new Request.Builder()
                        .url("http://127.0.0.1:" + server.getAddress().getPort() + "/echo")
                        .header("Authorization", "Bearer secret-token")
                        .post(RequestBody.create(LONG, MediaType.get("text/plain")))
                        .build();
        try (var response = client.newCall(request).execute()) {
            return response.body().string();
        }
    }

    private List<String> messages() {
        return logs.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    @Test
    void truncatesBodiesAndMasksAuthorizationByDefault() throws Exception {
        String body = call(OkHttpUtils.okHttpClientBuilder().build());
        // 日志截断不影响调用方读取完整响应
        assertThat(body).hasSize(5000);
        assertThat(messages())
                .hasSize(2)
                .allSatisfy(
                        message ->
                                assertThat(message)
                                        .doesNotContain("secret-token")
                                        .doesNotContain("x".repeat(2001))
                                        .contains("x".repeat(2000) + "...(truncated)"));
        assertThat(messages().get(0)).contains("authorization=[******]");
    }

    @Test
    void logsEverythingInsideFullScope() throws Exception {
        var client = OkHttpUtils.okHttpClientBuilder().build();
        String body = HttpLog.full(() -> {
            try {
                return call(client);
            } catch (Exception error) {
                throw new IllegalStateException(error);
            }
        });
        assertThat(body).hasSize(5000);
        assertThat(messages()).allSatisfy(message -> assertThat(message).contains(LONG).doesNotContain("(truncated)"));
        assertThat(HttpLog.isFull()).isFalse();
    }

    @Test
    void configurableLimitAndMasks() throws Exception {
        var interceptor = new OkHttpLoggingInterceptor();
        interceptor.setMaxBodyLength(10);
        interceptor.setMaskHeaders(List.of());
        call(new OkHttpClient.Builder().addInterceptor(interceptor).build());
        assertThat(messages().get(0)).contains("secret-token").contains("xxxxxxxxxx...(truncated)");
    }
}
