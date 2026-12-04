package com.iminling.script.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.iminling.script.spi.*;
import com.iminling.web.annotation.EnableResolve;
import com.iminling.web.constant.ResolveStrategy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;

import jakarta.servlet.http.HttpServletRequest;

import java.net.URI;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.Callable;

/** 在真实容器上验证请求改写、响应改写、跳过条件和失败处理。 */
@SpringBootTest(
        classes = ApiScriptFilterTest.Application.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "app.script.api.enabled=true",
            "app.script.api.max-body-size=1KB",
            "app.script.secrets.sign-key=k1",
            "app.script.points.[api.customize].timeout=5s"
        })
class ApiScriptFilterTest {
    private static final String HEAD =
            "import com.iminling.script.api.ScriptContext\nimport com.iminling.script.web.ApiScript\n"
                    + "import com.iminling.script.web.ApiRequest\nimport com.iminling.script.web.ApiRequestResult\n"
                    + "import com.iminling.script.web.ApiResponse\nimport com.iminling.script.web.ApiResponseResult\n"
                    + "class S implements ApiScript {\n private final ScriptContext ctx\n"
                    + " S(ScriptContext ctx) { this.ctx = ctx }\n ApiRequestResult handleRequest(ApiRequest request) {\n";

    private static final Map<String, String> SCRIPTS =
            Map.of(
                    "full",
                    HEAD
                            + """
                              def input = ctx.json().readMap(request.body)
                              if (request.header('X-Sign') != ctx.crypto().md5Hex((input['n'] as String) + ctx.secret('sign-key'))) {
                                  return ApiRequestResult.reject(401, '{"err":"sign"}')
                              }
                              return ApiRequestResult.verified(ctx.json().write([name: input['n']])).withQuery([source: request.customer])
                            }
                            ApiResponseResult handleResponse(ApiResponse response) {
                              return ApiResponseResult.of('wrapped:' + response.status + ':' + response.body).withHeader('X-Script', '1')
                            }
                            }
                            """,
                    "request", HEAD + "return ApiRequestResult.useDefaultVerification(null).withQuery([source: 'script']) } }",
                    "missing", HEAD + "return null } }",
                    "broken", HEAD + "throw new IllegalStateException('inner-detail') } }",
                    "badresponse",
                    HEAD
                            + "return ApiRequestResult.verified(null) }\n"
                            + "ApiResponseResult handleResponse(ApiResponse response) { throw new IllegalStateException('x') } }",
                    "uncompilable", HEAD + "new File('a') } }");

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(Controller.class)
    static class Application {
        @Bean
        BindingSource bindingSource() {
            return (point, scope) -> {
                String customer = scope.get("customer");
                if ("only-api".equals(customer))
                    return "POST /task/{id}".equals(scope.get("api"))
                            ? new ScriptBinding("broken", "1")
                            : null;
                return scope.size() == 1 && SCRIPTS.containsKey(customer)
                        ? new ScriptBinding(customer, "1", null, Set.of("sign-key"), Set.of())
                        : null;
            };
        }

        @Bean
        ArtifactSource artifactSource() {
            return (name, version) -> new ScriptArtifact(name, version, SCRIPTS.get(name));
        }

        @Bean
        ApiCustomerResolver customerResolver() {
            return appKey -> appKey.startsWith("ak-") ? appKey.substring(3) : null;
        }
    }

    record Task(String name) {}

    @RestController
    static class Controller {
        @Autowired RestTemplate template;

        @PostMapping("/task/{id}")
        public ResponseEntity<String> task(
                @PathVariable String id,
                @RequestBody Task task,
                @RequestParam(required = false) String source,
                HttpServletRequest request) {
            return ResponseEntity.ok(
                    id + "," + task.name() + "," + source + "," + ApiScriptRequests.isVerified(request));
        }

        @EnableResolve(ResolveStrategy.ARGUMENTS)
        @PostMapping("/resolve")
        public ResponseEntity<String> resolve(String name) {
            return ResponseEntity.ok("resolved " + name);
        }

        @PostMapping("/form")
        public ResponseEntity<String> form(@RequestParam String name) {
            return ResponseEntity.ok("form " + name);
        }

        @PostMapping("/fail")
        public String fail() {
            throw new IllegalStateException("business");
        }

        @PostMapping("/async")
        public Callable<ResponseEntity<String>> async(@RequestBody Task task) {
            return () -> ResponseEntity.ok("async " + task.name());
        }

        @PostMapping("/download")
        public ResponseEntity<byte[]> download() {
            return ResponseEntity.ok()
                    .header("Content-Type", "application/octet-stream")
                    .body(new byte[] {1, 2, 3});
        }

        @GetMapping("/forward")
        public ResponseEntity<String> forward(@RequestParam int port) {
            return ResponseEntity.ok(
                    template.postForObject(
                            "http://localhost:" + port + "/task/7?appKey=ak-broken",
                            Map.of("name", "std"),
                            String.class));
        }
    }

    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> post(String path, String body, String... headers) throws Exception {
        HttpRequest.Builder request =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body));
        if (headers.length > 0) request.headers(headers);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String sign(String name) {
        return org.apache.commons.codec.digest.DigestUtils.md5Hex(name + "k1");
    }

    @Test
    void rewritesRequestAndResponse() throws Exception {
        var response = post("/task/7?appKey=ak-full", "{\"n\":\"中文\"}", "X-Sign", sign("中文"));
        assertThat(response.body()).isEqualTo("wrapped:200:7,中文,full,true");
        assertThat(response.headers().firstValue("X-Script")).contains("1");

        assertThat(post("/resolve", "{\"n\":\"a\"}", "appKey", "ak-full", "X-Sign", sign("a")).body())
                .isEqualTo("wrapped:200:resolved a");
        assertThat(post("/async?appKey=ak-full", "{\"n\":\"a\"}", "X-Sign", sign("a")).body())
                .isEqualTo("wrapped:200:async a");
        assertThat(post("/fail?appKey=ak-full", "{\"n\":\"a\"}", "X-Sign", sign("a")).body())
                .startsWith("wrapped:")
                .contains("\"code\":500");

        var rejected = post("/task/7?appKey=ak-full", "{\"n\":\"a\"}", "X-Sign", "bad");
        assertThat(rejected.statusCode()).isEqualTo(401);
        assertThat(rejected.body()).isEqualTo("{\"err\":\"sign\"}");
    }

    @Test
    void keepsOriginalFlowWithoutScript() throws Exception {
        String standard = "{\"name\":\"std\"}";
        for (String path :
                List.of(
                        "/task/7",
                        "/task/7?appKey=unknown",
                        "/task/7?appKey=ak-none"))
            assertThat(post(path, standard).body()).as(path).isEqualTo("7,std,null,false");
        assertThat(post("/task/7?appKey=ak-request", standard).body())
                .isEqualTo("7,std,script,false");
        assertThat(post("/task/7?appKey=ak-broken", standard, "X-Internal-Call", "true").body())
                .isEqualTo("7,std,null,false");
        assertThat(post("/resolve?appKey=ak-only-api", standard).body()).isEqualTo("resolved std");
        assertThat(post("/task/7?appKey=ak-only-api", standard).statusCode()).isEqualTo(500);
        assertThat(post("/missing?appKey=ak-broken", standard).statusCode()).isEqualTo(404);
    }

    @Test
    void ambiguousIdentityUsesDefaultFlow() throws Exception {
        String signed = "{\"n\":\"a\",\"name\":\"std\"}";
        assertThat(post("/task/7?appKey=ak-full", signed, "X-Sign", sign("a"), "appKey", "ak-other").body())
                .isEqualTo("7,std,null,false");
        assertThat(post("/task/7?appKey=ak-full&appKey=ak-other", signed, "X-Sign", sign("a")).body())
                .isEqualTo("7,std,null,false");
        assertThat(post("/task/7?appKey=ak-full", signed, "X-Sign", sign("a"), "appKey", "ak-full").body())
                .isEqualTo("wrapped:200:7,a,full,true");
    }

    @Test
    void responseScriptAppliesToPathsWithExtension() throws Exception {
        assertThat(post("/task/ORD.2026.001?appKey=ak-full", "{\"n\":\"a\"}", "X-Sign", sign("a")).body())
                .isEqualTo("wrapped:200:ORD.2026.001,a,full,true");
    }

    @Test
    void formRequestsKeepOriginalFlow() throws Exception {
        var request =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/form?appKey=ak-broken"))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString("name=std"));
        assertThat(client.send(request.build(), HttpResponse.BodyHandlers.ofString()).body())
                .isEqualTo("form std");
    }

    @Test
    void defaultRestTemplateSkipsScript() throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/forward?port=" + port));
        assertThat(client.send(request.build(), HttpResponse.BodyHandlers.ofString()).body())
                .isEqualTo("7,std,null,false");
    }

    @Test
    void failuresReturnUnifiedErrorWithoutDetails() throws Exception {
        for (String customer : List.of("missing", "broken", "badresponse", "uncompilable")) {
            var response = post("/task/7?appKey=ak-" + customer, "{\"name\":\"std\"}");
            assertThat(response.statusCode()).as(customer).isEqualTo(500);
            assertThat(response.body())
                    .as(customer)
                    .contains("\"code\":500")
                    .doesNotContain("inner-detail", "std", "File");
        }
        assertThat(post("/task/7?appKey=ak-request", "x".repeat(1025)).statusCode()).isEqualTo(413);
    }

    @Test
    void leavesBinaryResponsesUntouched() throws Exception {
        var request =
                HttpRequest.newBuilder(
                                URI.create("http://localhost:" + port + "/download?appKey=ak-full"))
                        .header("X-Sign", sign("a"))
                        .POST(HttpRequest.BodyPublishers.ofString("{\"n\":\"a\"}"));
        assertThat(client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray()).body())
                .containsExactly(1, 2, 3);
    }
}
