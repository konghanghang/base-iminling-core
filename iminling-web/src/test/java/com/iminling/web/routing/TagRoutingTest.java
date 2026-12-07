package com.iminling.web.routing;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@SpringBootTest(
        classes = TagRoutingTest.App.class,
        properties = {"app.tag-routing.enabled=true", "app.context.enabled=true"})
@AutoConfigureMockMvc
class TagRoutingTest {
    private static final List<HttpServer> SERVERS = new ArrayList<>();

    @Autowired private MockMvc mvc;

    @FeignClient(name = "mixed")
    interface MixedClient {
        @GetMapping("/who")
        String who();
    }

    @FeignClient(name = "gray-only")
    interface GrayOnlyClient {
        @GetMapping("/who")
        String who();
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @EnableFeignClients(clients = {MixedClient.class, GrayOnlyClient.class})
    @Import(Api.class)
    static class App {}

    @RestController
    static class Api {
        @Autowired private MixedClient mixed;
        @Autowired private GrayOnlyClient grayOnly;

        @GetMapping("/mixed")
        String mixed() {
            return mixed.who();
        }

        @GetMapping("/gray-only")
        String grayOnly() {
            return grayOnly.who();
        }
    }

    // 返回实例名和收到的标签头
    private static String start(String name) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/who",
                exchange -> {
                    String tag = exchange.getRequestHeaders().getFirst("X-Route-Tag");
                    byte[] body =
                            ("{\"code\":200,\"data\":\"" + name + ":" + tag + "\"}")
                                    .getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        server.start();
        SERVERS.add(server);
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @DynamicPropertySource
    static void instances(DynamicPropertyRegistry registry) throws IOException {
        String prefix = "spring.cloud.discovery.client.simple.instances.";
        String base = start("base");
        String gray = start("gray");
        String blue = start("blue");
        registry.add(prefix + "mixed[0].uri", () -> base);
        registry.add(prefix + "mixed[1].uri", () -> gray);
        registry.add(prefix + "mixed[1].metadata.tag", () -> "gray");
        registry.add(prefix + "mixed[2].uri", () -> blue);
        registry.add(prefix + "mixed[2].metadata.tag", () -> "blue");
        registry.add(prefix + "gray-only[0].uri", () -> gray);
        registry.add(prefix + "gray-only[0].metadata.tag", () -> "gray");
    }

    @AfterAll
    static void stop() {
        SERVERS.forEach(server -> server.stop(0));
    }

    private String call(String path, String tag) throws Exception {
        var request = MockMvcRequestBuilders.get(path);
        if (tag != null) request.header("X-Route-Tag", tag);
        return mvc.perform(request).andReturn().getResponse().getContentAsString();
    }

    @Test
    void prefersSameTagThenBaseline() throws Exception {
        // 多次调用覆盖轮询
        for (int i = 0; i < 4; i++) {
            assertThat(call("/mixed", "gray")).contains("gray:gray");
            assertThat(call("/mixed", "blue")).contains("blue:blue");
            assertThat(call("/mixed", "other")).contains("base:other");
            assertThat(call("/mixed", null)).contains("base:null");
        }
    }

    @Test
    void neverSendsUntaggedRequestToTaggedInstance() throws Exception {
        assertThat(call("/gray-only", "gray")).contains("gray:gray");
        assertThat(call("/gray-only", null)).doesNotContain("gray:").contains("500");
        assertThat(call("/gray-only", "blue")).doesNotContain("gray:").contains("500");
    }

    @Test
    void requiresContextPropagation() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(TagRoutingAutoConfiguration.class))
                .withPropertyValues("app.tag-routing.enabled=true", "app.trace.enabled=false")
                .run(
                        context ->
                                assertThat(context)
                                        .getFailure()
                                        .rootCause()
                                        .hasMessageContaining("app.context.enabled"));
    }
}
