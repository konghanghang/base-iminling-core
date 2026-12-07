package com.iminling.web.trace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.iminling.web.config.CustomizeMvcAutoConfiguration;
import com.iminling.web.config.WebBeanAutoConfiguration;
import com.iminling.web.context.ContextAutoConfiguration;
import com.iminling.web.context.ContextFilter;
import com.iminling.web.context.ContextHolder;
import com.iminling.web.context.ContextSnapshot;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

class TraceTest {
    private static final String HEX32 = "[0-9a-f]{32}";
    private static String upstream;
    private static final AtomicReference<String> received = new AtomicReference<>();
    private static final AtomicReference<String> logged = new AtomicReference<>();
    private HttpServer server;

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    static class WebConfig {
        @Bean
        Api api(RestTemplate template) {
            return new Api(template);
        }
    }

    @RestController
    static class Api {
        private final RestTemplate template;

        Api(RestTemplate template) {
            this.template = template;
        }

        @GetMapping("/call")
        String call() {
            logged.set(MDC.get(TraceIds.MDC_KEY));
            return template.getForObject(upstream + "/echo", String.class);
        }
    }

    private final WebApplicationContextRunner runner =
            new WebApplicationContextRunner()
                    .withConfiguration(
                            AutoConfigurations.of(
                                    WebBeanAutoConfiguration.class,
                                    CustomizeMvcAutoConfiguration.class,
                                    ContextAutoConfiguration.class,
                                    TraceAutoConfiguration.class))
                    .withUserConfiguration(WebConfig.class);

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/echo",
                exchange -> {
                    received.set(exchange.getRequestHeaders().getFirst(TraceIds.HEADER));
                    byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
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
        ContextHolder.clear();
    }

    private static MockMvc mvc(org.springframework.context.ApplicationContext context) {
        return MockMvcBuilders.webAppContextSetup(
                        (org.springframework.web.context.WebApplicationContext) context)
                .addFilters(context.getBean(ContextFilter.class))
                .build();
    }

    @Test
    void generatesTraceIdAndCarriesItToLogsDownstreamAndResponse() {
        runner.run(
                context -> {
                    var response = mvc(context).perform(get("/call")).andReturn().getResponse();
                    String id = response.getHeader(TraceIds.HEADER);
                    assertThat(id).matches(HEX32);
                    assertThat(logged.get()).isEqualTo(id);
                    assertThat(received.get()).isEqualTo(id);
                    // 请求结束后线程上不残留
                    assertThat(MDC.get(TraceIds.MDC_KEY)).isNull();
                });
    }

    @Test
    void reusesIncomingIdOrTraceparentAndRejectsUnsafeValues() {
        runner.run(
                context -> {
                    var mvc = mvc(context);
                    assertThat(mvc.perform(get("/call").header(TraceIds.HEADER, "abc-123"))
                                    .andReturn().getResponse().getHeader(TraceIds.HEADER))
                            .isEqualTo("abc-123");
                    assertThat(mvc.perform(get("/call").header("traceparent",
                                            "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01"))
                                    .andReturn().getResponse().getHeader(TraceIds.HEADER))
                            .isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
                    assertThat(mvc.perform(get("/call").header(TraceIds.HEADER, "bad value\n[x]"))
                                    .andReturn().getResponse().getHeader(TraceIds.HEADER))
                            .matches(HEX32);
                });
    }

    @Test
    void disabledLeavesResponseUntouched() {
        runner.withPropertyValues("app.trace.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(TracePropagator.class).doesNotHaveBean(ContextFilter.class));
    }

    @Test
    void snapshotAndScheduledTasksCarryTraceInMdc() throws Exception {
        var executor = Executors.newSingleThreadExecutor();
        try {
            ContextHolder.put(TraceIds.HEADER, "t-1");
            assertThat(MDC.get(TraceIds.MDC_KEY)).isEqualTo("t-1");
            var seen = new AtomicReference<String>();
            executor.submit(ContextSnapshot.capture().wrap(() -> seen.set(MDC.get(TraceIds.MDC_KEY)))).get();
            assertThat(seen.get()).isEqualTo("t-1");
            assertThat(executor.submit(() -> MDC.get(TraceIds.MDC_KEY)).get()).isNull();

            executor.submit(TraceIds.withNewTrace(() -> seen.set(MDC.get(TraceIds.MDC_KEY)))).get();
            assertThat(seen.get()).matches(HEX32).isNotEqualTo("t-1");
            assertThat(executor.submit(() -> MDC.get(TraceIds.MDC_KEY)).get()).isNull();
        } finally {
            executor.shutdown();
        }
    }

    @Test
    void addsTraceIdToDefaultLogPattern() {
        var environment = new StandardEnvironment();
        new TraceLogPatternPostProcessor().postProcessEnvironment(environment, null);
        assertThat(environment.getProperty("logging.pattern.correlation")).isEqualTo("[%X{traceId:-}] ");

        var custom = new MockEnvironment().withProperty("logging.pattern.correlation", "[custom] ");
        new TraceLogPatternPostProcessor().postProcessEnvironment(custom, null);
        assertThat(custom.getProperty("logging.pattern.correlation")).isEqualTo("[custom] ");

        var off = new MockEnvironment().withProperty("app.trace.enabled", "false");
        new TraceLogPatternPostProcessor().postProcessEnvironment(off, null);
        assertThat(off.getProperty("logging.pattern.correlation")).isNull();
    }

    @Test
    void parsesTraceparent() {
        assertThat(TraceIds.fromTraceparent("00-00000000000000000000000000000000-00f067aa0ba902b7-01")).isNull();
        assertThat(TraceIds.fromTraceparent("garbage")).isNull();
        assertThat(TraceIds.newId()).matches(HEX32);
    }
}
