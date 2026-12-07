package com.iminling.web.context;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.iminling.web.config.WebBeanAutoConfiguration;
import com.iminling.web.config.CustomizeMvcAutoConfiguration;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.*;
import org.springframework.core.task.TaskDecorator;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executors;

class ContextPropagationTest {
    private static String upstream;
    private HttpServer server;

    private final WebApplicationContextRunner runner =
            new WebApplicationContextRunner()
                    .withConfiguration(
                            AutoConfigurations.of(
                                    WebBeanAutoConfiguration.class,
                                    CustomizeMvcAutoConfiguration.class,
                                    ContextAutoConfiguration.class))
                    .withUserConfiguration(WebConfig.class);

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    static class WebConfig {
        @Bean
        ProxyController proxyController(RestTemplate template) {
            return new ProxyController(template);
        }
    }

    @RestController
    static class ProxyController {
        private final RestTemplate template;

        ProxyController(RestTemplate template) {
            this.template = template;
        }

        @GetMapping("/proxy")
        public String proxy() {
            assertEquals("t-1", MDC.get("X-Tenant"));
            return template.getForObject(upstream + "/echo", String.class);
        }
    }

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/echo",
                exchange -> {
                    String tenant = exchange.getRequestHeaders().getFirst("X-Tenant");
                    String secret = exchange.getRequestHeaders().getFirst("X-Secret");
                    byte[] body = (tenant + "|" + secret).getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        server.start();
        upstream = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void propagatesWhitelistedHeadersToRestTemplateAndClearsAfterRequest() {
        runner.withPropertyValues(
                        "app.context.enabled=true",
                        "app.context.headers=X-Tenant",
                        "app.context.mdc=true")
                .run(
                        context -> {
                            var mvc =
                                    MockMvcBuilders.webAppContextSetup(context)
                                            .addFilters(context.getBean(ContextFilter.class))
                                            .build();
                            mvc.perform(
                                            get("/proxy")
                                                    .header("X-Tenant", "t-1")
                                                    .header("X-Secret", "s"))
                                    .andExpect(status().isOk())
                                    .andExpect(content().string("t-1|null"));
                            assertTrue(ContextHolder.getAll().isEmpty());
                            assertNull(MDC.get("X-Tenant"));
                            assertFalse(context.containsBean("contextTaskDecorator"));
                        });
    }

    @Test
    void skipsNonAsciiValuesAndRestoresOuterMdc() {
        runner.withPropertyValues(
                        "app.context.enabled=true",
                        "app.context.headers=X-Tenant,X-Secret",
                        "app.context.mdc=true")
                .run(
                        context -> {
                            var mvc =
                                    MockMvcBuilders.webAppContextSetup(context)
                                            .addFilters(context.getBean(ContextFilter.class))
                                            .build();
                            MDC.put("X-Tenant", "outer");
                            try {
                                mvc.perform(
                                                get("/proxy")
                                                        .header("X-Tenant", "t-1")
                                                        .header("X-Secret", "\u00e9"))
                                        .andExpect(status().isOk())
                                        .andExpect(content().string("t-1|null"));
                                assertEquals("outer", MDC.get("X-Tenant"));
                                assertNull(MDC.get("X-Secret"));
                            } finally {
                                MDC.clear();
                            }
                        });
    }

    @Test
    void disabledWhenContextAndTraceAreOff() {
        runner.withPropertyValues("app.trace.enabled=false").run(
                context -> {
                    assertTrue(context.getBeansOfType(ContextFilter.class).isEmpty());
                    assertTrue(
                            context.getBeansOfType(ContextPropagationInterceptor.class).isEmpty());
                });
    }

    @Test
    void snapshotRestoresContextInWorkerThread() throws Exception {
        runner.withPropertyValues("app.context.enabled=true", "app.context.async=true")
                .run(
                        context -> {
                            TaskDecorator decorator = context.getBean(TaskDecorator.class);
                            var executor = Executors.newSingleThreadExecutor();
                            try {
                                ContextHolder.put("X-Tenant", "t-2");
                                var seen = new String[1];
                                executor.submit(
                                                decorator.decorate(
                                                        () -> seen[0] = ContextHolder.get("X-Tenant")))
                                        .get();
                                assertEquals("t-2", seen[0]);
                                assertEquals(
                                        Map.of(),
                                        executor.submit(ContextHolder::getAll).get());
                            } finally {
                                ContextHolder.clear();
                                executor.shutdown();
                            }
                        });
    }
}
