package com.iminling.web.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;

/** 请求日志默认开启时，异步接口的响应体应完整返回。 */
@SpringBootTest(
        classes = AsyncResponseTest.Application.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
class AsyncResponseTest {
    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(Controller.class)
    static class Application {}

    @RestController
    static class Controller {
        @PostMapping("/callable")
        public Callable<ResponseEntity<String>> callable(@RequestBody String body) {
            return () -> ResponseEntity.ok("callable " + body);
        }

        @GetMapping("/deferred")
        public DeferredResult<ResponseEntity<String>> deferred() {
            var result = new DeferredResult<ResponseEntity<String>>();
            CompletableFuture.runAsync(() -> result.setResult(ResponseEntity.ok("deferred")));
            return result;
        }

        @GetMapping("/streaming")
        public ResponseEntity<StreamingResponseBody> streaming() {
            return ResponseEntity.ok(
                    output -> output.write("streaming".getBytes(StandardCharsets.UTF_8)));
        }

        @GetMapping("/sync")
        public ResponseEntity<String> sync() {
            return ResponseEntity.ok("sync");
        }
    }

    @LocalServerPort int port;

    @Test
    void returnsAsyncResponseBody() throws Exception {
        assertEquals("sync", send("/sync", null));
        assertEquals("callable a", send("/callable", "a"));
        assertEquals("deferred", send("/deferred", null));
        assertEquals("streaming", send("/streaming", null));
    }

    private String send(String path, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (body != null)
            request.header("Content-Type", "text/plain")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
        return HttpClient.newHttpClient()
                .send(request.build(), HttpResponse.BodyHandlers.ofString())
                .body();
    }
}
