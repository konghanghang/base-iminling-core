package com.iminling.script.engine;

import static org.assertj.core.api.Assertions.*;

import com.iminling.script.TestPoints.*;
import com.iminling.script.api.*;
import com.iminling.script.api.ScriptException.Reason;
import com.iminling.script.spi.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.io.IOException;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

class ScriptRuntimeTest {
    private final Map<String, ScriptBinding> bindings = new ConcurrentHashMap<>();
    private final Map<String, String> sources = new ConcurrentHashMap<>();
    private final AtomicInteger artifactReads = new AtomicInteger();
    private final List<String> events = new CopyOnWriteArrayList<>();
    private final List<ScriptHttpCall> calls = new CopyOnWriteArrayList<>();
    private volatile boolean bindingsDown;

    private final ScriptRuntime runtime =
            ScriptRuntime.builder(this::findBinding, this::findArtifact)
                    .secrets(Map.of("token", "t-1", "other", "t-2")::get)
                    .http(
                            call -> {
                                calls.add(call);
                                if (calls.size() == 1) throw new IOException("reset");
                                return new ScriptHttpResponse(200, Map.of("X-Id", "7"), "ok");
                            })
                    .listener(
                            new ScriptListener() {
                                @Override
                                public void onInvocation(
                                        String point,
                                        ScriptArtifact artifact,
                                        Reason reason,
                                        Duration elapsed) {
                                    events.add(point + ":" + artifact.getVersion() + ":" + reason);
                                }

                                @Override
                                public void onCompileFailure(
                                        String point, ScriptArtifact artifact, ScriptException error) {
                                    events.add("compile:" + artifact.getVersion());
                                    throw new IllegalStateException("listener");
                                }
                            })
                    .build();

    @AfterEach
    void close() {
        runtime.close();
    }

    private ScriptBinding findBinding(String point, Map<String, String> scope) throws IOException {
        if (bindingsDown) throw new IOException("down");
        return bindings.get(point + scope);
    }

    private ScriptArtifact findArtifact(String name, String version) {
        artifactReads.incrementAndGet();
        String source = sources.get(name + ":" + version);
        return source == null ? null : new ScriptArtifact(name, version, source);
    }

    private static String script(Class<?> point, String signature, String body) {
        return "import com.iminling.script.api.ScriptContext\nimport " + point.getCanonicalName()
                + "\nclass S implements " + point.getSimpleName()
                + " {\n private final ScriptContext ctx\n S(ScriptContext ctx) { this.ctx = ctx }\n "
                + signature + " {\n" + body + "\n}\n}";
    }

    private void bind(String point, String scope, String version, String source) {
        sources.put("s:" + version, source);
        bindings.put(point + scope, new ScriptBinding("s", version));
    }

    private static String strict(String body) {
        return script(Strict.class, "Object run(Object input)", body);
    }

    private static Reason reasonOf(Throwable error) {
        return ((ScriptException) error).getReason();
    }

    @Test
    void fallsBackFromSpecificToBroadScopeWithoutCrossingCompanies() {
        bind("test.strict", "{company=1}", "company", strict("'company'"));
        bind("test.strict", "{task=9, company=1}", "task", strict("'task'"));
        Scope company = Scope.of("company", 1);

        assertThat(runtime.get(Strict.class, company.and("task", 9)).run("")).isEqualTo("task");
        assertThat(runtime.get(Strict.class, company.and("task", 8)).run("")).isEqualTo("company");
        assertThat(runtime.get(Strict.class, company).run("")).isEqualTo("company");
        Strict other = runtime.get(Strict.class, Scope.of("company", 2).and("task", 9));
        assertThat(catchThrowable(() -> other.run("")))
                .satisfies(error -> assertThat(reasonOf(error)).isEqualTo(Reason.NOT_BOUND));

        runtime.registerDefault(Strict.class, input -> "default");
        assertThat(other.run("")).isEqualTo("default");
        assertThatThrownBy(() -> runtime.registerDefault(Strict.class, input -> ""))
                .hasMessageContaining("重复注册");
    }

    @Test
    void refreshOnlyReloadsChangedBindingsAndKeepsLastGoodVersion() {
        bind("test.strict", "{company=1}", "1", strict("'v1'"));
        Strict point = runtime.get(Strict.class, Scope.of("company", 1));
        assertThat(point.run("")).isEqualTo("v1");
        runtime.refresh();
        assertThat(artifactReads).hasValue(1);

        bind("test.strict", "{company=1}", "2", strict("'v2'"));
        assertThat(point.run("")).isEqualTo("v1");
        runtime.refresh("test.strict");
        assertThat(point.run("")).isEqualTo("v2");

        bind("test.strict", "{company=1}", "3", strict("broken("));
        runtime.refresh();
        runtime.refresh();
        assertThat(point.run("")).isEqualTo("v2");
        assertThat(events).containsOnlyOnce("compile:3");

        bindingsDown = true;
        runtime.refresh();
        assertThat(point.run("")).isEqualTo("v2");
        bindingsDown = false;

        bindings.clear();
        runtime.refresh();
        assertThat(catchThrowable(() -> point.run("")))
                .satisfies(error -> assertThat(reasonOf(error)).isEqualTo(Reason.NOT_BOUND));
    }

    @Test
    void storageFailureIsNotCachedButMissingArtifactIsRetriedOnRefresh() {
        bind("test.strict", "{company=1}", "1", strict("'ok'"));
        Strict point = runtime.get(Strict.class, Scope.of("company", 1));
        bindingsDown = true;
        assertThat(catchThrowable(() -> point.run("")))
                .satisfies(error -> assertThat(reasonOf(error)).isEqualTo(Reason.LOAD));
        bindingsDown = false;
        assertThat(point.run("")).isEqualTo("ok");

        bindings.put("test.strict{company=2}", new ScriptBinding("s", "late"));
        Strict late = runtime.get(Strict.class, Scope.of("company", 2));
        assertThat(catchThrowable(() -> late.run("")))
                .satisfies(error -> assertThat(reasonOf(error)).isEqualTo(Reason.LOAD));
        sources.put("s:late", strict("'late'"));
        runtime.refresh();
        assertThat(late.run("")).isEqualTo("late");
    }

    @Test
    void timeoutInterruptsLoopAndReleasesWorker() throws Exception {
        runtime.registerDefault(WithDefault.class, input -> "default");
        bind(
                "test.default",
                "{}",
                "1",
                script(
                        WithDefault.class,
                        "String run(String input)",
                        "long i = 0\nwhile (input == 'loop') { try { i++ } catch (Throwable e) { } }\nreturn 'done'"));
        WithDefault point = runtime.get(WithDefault.class, Scope.empty());
        assertThat(point.run("loop")).isEqualTo("default");
        // 只有一个线程且不排队，能再次正常执行说明死循环已退出
        org.awaitility.Awaitility.await()
                .atMost(Duration.ofSeconds(3))
                .untilAsserted(() -> assertThat(point.run("x")).isEqualTo("done"));
        assertThat(events).contains("test.default:1:TIMEOUT", "test.default:1:null");
    }

    @Test
    void rejectsWhenSaturated() throws Exception {
        runtime.registerDefault(WithDefault.class, input -> "default");
        bind(
                "test.default",
                "{}",
                "1",
                script(
                        WithDefault.class,
                        "String run(String input)",
                        "while (input == 'loop') { }\nreturn 'done'"));
        WithDefault point = runtime.get(WithDefault.class, Scope.empty());
        assertThat(point.run("warm")).isEqualTo("done");
        CompletableFuture<String> busy = CompletableFuture.supplyAsync(() -> point.run("loop"));
        org.awaitility.Awaitility.await()
                .pollInterval(Duration.ofMillis(5))
                .until(
                        () -> {
                            point.run("x");
                            return events.contains("test.default:1:REJECTED");
                        });
        assertThat(busy.get(5, TimeUnit.SECONDS)).isEqualTo("default");
        // 串行调用不会因线程尚未回到空闲状态而被拒绝
        org.awaitility.Awaitility.await().until(() -> point.run("x").equals("done"));
        for (int i = 0; i < 500; i++) assertThat(point.run("x")).isEqualTo("done");
    }

    @Test
    void skipReturnsEmptyValuesAndFailWrapsCause() {
        Skipping point = runtime.get(Skipping.class, Scope.empty());
        assertThat(point.list()).isEmpty();
        assertThat(point.map()).isEmpty();
        assertThat(point.number()).isZero();
        assertThat(point.text()).isNull();

        bind("test.strict", "{company=1}", "1", strict("throw new IllegalStateException('bad')"));
        assertThatThrownBy(() -> runtime.get(Strict.class, Scope.of("company", 1)).run(""))
                .isInstanceOf(ScriptException.class)
                .hasRootCauseInstanceOf(IllegalStateException.class)
                .satisfies(error -> assertThat(reasonOf(error)).isEqualTo(Reason.EXECUTION));
        WithDefault early = runtime.get(WithDefault.class, Scope.empty());
        assertThatThrownBy(() -> early.run("")).hasMessageContaining("没有注册默认实现");
        runtime.registerDefault(WithDefault.class, input -> "late");
        assertThat(early.run("")).isEqualTo("late");
    }

    @Test
    void refreshDuringFirstLoadDoesNotLeaveStaleBinding() throws Exception {
        bind("test.strict", "{company=1}", "1", strict("'v1'"));
        CountDownLatch reading = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        ArtifactSource slow =
                (name, version) -> {
                    if (version.equals("1")) {
                        reading.countDown();
                        resume.await();
                    }
                    return findArtifact(name, version);
                };
        try (ScriptRuntime racing = ScriptRuntime.builder(this::findBinding, slow).build()) {
            Strict point = racing.get(Strict.class, Scope.of("company", 1));
            var first = CompletableFuture.supplyAsync(() -> point.run(""));
            reading.await();
            bind("test.strict", "{company=1}", "2", strict("'v2'"));
            racing.refresh();
            resume.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo("v2");
            assertThat(point.run("")).isEqualTo("v2");
        }
    }

    @Test
    void separatesDefaultImplementationErrorsFromScriptErrors() {
        AtomicInteger runs = new AtomicInteger();
        runtime.registerDefault(
                WithDefault.class,
                input -> {
                    runs.incrementAndGet();
                    throw new ScriptException(Reason.NOT_BOUND, "inner");
                });
        assertThatThrownBy(() -> runtime.get(WithDefault.class, Scope.empty()).run(""))
                .hasMessage("inner");
        assertThat(runs).hasValue(1);

        bind(
                "test.strict",
                "{company=1}",
                "1",
                strict(
                        "throw new com.iminling.script.api.ScriptException("
                                + "com.iminling.script.api.ScriptException.Reason.INTERRUPTED, 'fake')"));
        assertThat(catchThrowable(() -> runtime.get(Strict.class, Scope.of("company", 1)).run("")))
                .satisfies(error -> assertThat(reasonOf(error)).isEqualTo(Reason.EXECUTION));
    }

    @Test
    void findBoundPinsVersionAndReportsImplementedMethods() {
        Scope scope = Scope.of("customer", "a").and("api", "x");
        assertThat(runtime.findBound(Isolated.class, scope)).isEmpty();
        String both =
                "import com.iminling.script.TestPoints.Isolated\nclass S implements Isolated {"
                        + " String first(String input) { 'v1' }\n String second(String input) { 'v1' } }";
        bind("test.isolated", "{customer=a}", "1", both);
        runtime.refresh();
        Isolated pinned = runtime.findBound(Isolated.class, scope).orElseThrow();
        assertThat(ScriptRuntime.isImplemented(pinned, "second", String.class)).isTrue();

        bind(
                "test.isolated",
                "{customer=a}",
                "2",
                "import com.iminling.script.TestPoints.Isolated\nclass S implements Isolated {"
                        + " String first(String input) { 'v2' } }");
        runtime.refresh();
        assertThat(pinned.first("")).isEqualTo("v1");
        Isolated updated = runtime.findBound(Isolated.class, scope).orElseThrow();
        assertThat(updated.first("")).isEqualTo("v2");
        assertThat(updated.second("")).isEqualTo("default");
        assertThat(ScriptRuntime.isImplemented(updated, "second", String.class)).isFalse();
    }

    @Test
    void limitsShareOfSingleCustomer() throws Exception {
        String source =
                "import com.iminling.script.TestPoints.Isolated\nclass S implements Isolated {"
                        + " String first(String input) { while (input == 'loop') { }\n return 'done' } }";
        bind("test.isolated", "{customer=slow}", "1", source);
        bind("test.isolated", "{customer=other}", "1", source);
        PointOptions options =
                new PointOptions().maxConcurrency(4).timeout(Duration.ofSeconds(1)).maxShare(0.5);
        try (ScriptRuntime limited =
                ScriptRuntime.builder(this::findBinding, this::findArtifact)
                        .pointOptions("test.isolated", options)
                        .build()) {
            Isolated slow = limited.get(Isolated.class, Scope.of("customer", "slow"));
            Isolated other = limited.get(Isolated.class, Scope.of("customer", "other"));
            assertThat(slow.first("")).isEqualTo("done");
            List<CompletableFuture<Throwable>> loops = new ArrayList<>();
            ExecutorService callers = Executors.newFixedThreadPool(3);
            for (int i = 0; i < 3; i++)
                loops.add(
                        CompletableFuture.supplyAsync(
                                () -> catchThrowable(() -> slow.first("loop")), callers));
            // 上限为 2，第三个调用立即被拒绝，其他客户不受影响
            CompletableFuture.anyOf(loops.toArray(CompletableFuture[]::new)).get(5, TimeUnit.SECONDS);
            assertThat(other.first("")).isEqualTo("done");
            List<Reason> reasons = new ArrayList<>();
            for (var loop : loops) reasons.add(reasonOf(loop.get(5, TimeUnit.SECONDS)));
            assertThat(reasons)
                    .containsExactlyInAnyOrder(Reason.REJECTED, Reason.TIMEOUT, Reason.TIMEOUT);
            org.awaitility.Awaitility.await()
                    .ignoreExceptions()
                    .until(() -> slow.first("").equals("done"));
            callers.shutdown();
        }
    }

    @Test
    void closeRejectsNewCalls() {
        bind("test.strict", "{company=1}", "1", strict("'v1'"));
        Strict point = runtime.get(Strict.class, Scope.of("company", 1));
        assertThat(point.run("")).isEqualTo("v1");
        runtime.close();
        assertThat(catchThrowable(() -> point.run("")))
                .satisfies(error -> assertThat(reasonOf(error)).isEqualTo(Reason.REJECTED));
    }

    @Test
    void httpErrorsDoNotExposeSecrets() {
        ScriptHttpClient client = call -> new ScriptHttpResponse(200, Map.of(), "");
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        var http = new RestrictedHttp(client, Set.of("a.example"), () -> null, deadline);
        assertThatThrownBy(() -> http.get("http://a.example/?token=s3cret&n=a b").send())
                .hasMessageNotContaining("s3cret")
                .hasNoCause();
        assertThatThrownBy(() -> http.get("http://a.example/").header("X-Token", "s3cret\n"))
                .hasMessageNotContaining("s3cret");
        assertThatThrownBy(() -> http.get("http://a.example/").header("host", "b.example"))
                .hasMessageContaining("Host");
        var expiring =
                new RestrictedHttp(client, Set.of("a.example"), () -> null, System.nanoTime() + 900_000);
        assertThatThrownBy(() -> expiring.get("http://a.example/").send())
                .hasMessageContaining("已超时");
    }

    @Test
    void createsNewInstancePerCallAndPropagatesMdc() {
        sources.put(
                "s:1",
                """
                import com.iminling.script.TestPoints.Strict
                class S implements Strict {
                    private int count = 0
                    Object run(Object input) { return ++count }
                }
                """);
        bindings.put("test.strict{company=1}", new ScriptBinding("s", "1"));
        Strict point = runtime.get(Strict.class, Scope.of("company", 1));
        assertThat(point.run("")).isEqualTo(1);
        assertThat(point.run("")).isEqualTo(1);

        MDC.put("trace", "abc");
        try {
            PointDefinition definition = new PointDefinition(Strict.class, new PointOptions());
            PointExecutor executor = new PointExecutor(definition);
            long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
            assertThat(executor.execute(() -> MDC.get("trace"), null, deadline)).isEqualTo("abc");
            executor.close();
        } catch (Throwable error) {
            throw new AssertionError(error);
        } finally {
            MDC.clear();
        }
    }

    @Test
    void limitsCapabilitiesToPointAndBinding() {
        Map<String, String> bodies =
                Map.of(
                        "secret", "return ctx.secret('token')",
                        "undeclared", "return ctx.secret('other')",
                        "crypto", "return ctx.crypto().md5Hex('a')",
                        "host", "return ctx.http().get('http://evil.example/a').send().body",
                        "userinfo", "return ctx.http().get('http://api.example@evil.example/').send().body",
                        "scheme", "return ctx.http().get('file:///etc/hosts').send().body",
                        "http",
                                "def r = ctx.http().post('https://API.example/a?x=1').query('q', 'a b&c').form([k: 'v 1']).retry(1).send()\nreturn r.status + r.header('x-id') + r.body",
                        "cache",
                                "def c = ctx.cache()\nif (c.get('k') == null) { c.put('k', input, java.time.Duration.ofMinutes(1)) }\nreturn c.get('k')");
        Map<String, Capable> points = new HashMap<>();
        bodies.forEach(
                (name, body) -> {
                    sources.put("s:" + name, script(Capable.class, "String run(String input)", body));
                    bindings.put(
                            "test.capable{company=" + name + "}",
                            new ScriptBinding(
                                    "s", name, null, Set.of("token"), Set.of("api.example")));
                    points.put(name, runtime.get(Capable.class, Scope.of("company", name)));
                });
        assertThat(points.get("secret").run("")).isEqualTo("t-1");
        assertThatThrownBy(() -> points.get("undeclared").run("")).hasMessageContaining("未声明密钥");
        assertThatThrownBy(() -> points.get("crypto").run("")).hasMessageContaining("未声明能力");
        for (String name : List.of("host", "userinfo"))
            assertThatThrownBy(() -> points.get(name).run("")).hasMessageContaining("未允许访问主机");
        assertThatThrownBy(() -> points.get("scheme").run("")).hasMessageContaining("只支持 http");
        assertThat(calls).isEmpty();

        assertThat(points.get("http").run("")).isEqualTo("2007ok");
        assertThat(calls).hasSize(2);
        assertThat(calls.get(1).getUri()).hasToString("https://API.example/a?x=1&q=a+b%26c");
        assertThat(calls.get(1).getBody()).isEqualTo("k=v+1");
        assertThat(calls.get(1).getTimeout()).isLessThanOrEqualTo(Duration.ofSeconds(5));

        assertThat(points.get("cache").run("first")).isEqualTo("first");
        assertThat(points.get("cache").run("second")).isEqualTo("first");
    }

    @Test
    void masksPhoneNumbersAndRejectsOtherGroovyVersions() {
        assertThat(MaskingScriptLog.mask("a 13812345678, id 1381234567890"))
                .isEqualTo("a 138****5678, id 1381234567890");
        assertThatCode(() -> ScriptRuntime.requireGroovy4("4.0.33")).doesNotThrowAnyException();
        assertThatThrownBy(() -> ScriptRuntime.requireGroovy4("5.0.8"))
                .hasMessageContaining("groovy.version");
    }
}
