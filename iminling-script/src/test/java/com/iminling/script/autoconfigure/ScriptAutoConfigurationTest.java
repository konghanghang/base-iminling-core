package com.iminling.script.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iminling.common.crypto.RSAUtils;
import com.iminling.script.api.*;
import com.iminling.script.engine.ScriptRuntime;
import com.iminling.script.spi.*;
import com.iminling.web.context.ContextSnapshot;
import com.iminling.web.notice.ErrorNotifier;
import com.sun.net.httpserver.HttpServer;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;

class ScriptAutoConfigurationTest {
    @ExtensionPoint(
            name = "demo.greet",
            timeout = "5s",
            scopes = {"company"},
            capabilities = {Capability.HTTP, Capability.CRYPTO, Capability.SECRETS})
    public interface Greeter {
        String greet(String name);
    }

    static class DefaultGreeter implements Greeter {
        @Override
        public String greet(String name) {
            return "default " + name;
        }
    }

    private static final String SCRIPT =
            """
            import com.iminling.script.api.ScriptContext
            import com.iminling.script.autoconfigure.ScriptAutoConfigurationTest.Greeter

            class CompanyGreeter implements Greeter {
                static class Params { String url; Map<String, String> names; int times }

                private final ScriptContext ctx

                CompanyGreeter(ScriptContext ctx) { this.ctx = ctx }

                @Override
                String greet(String name) {
                    Params p = ctx.params(Params)
                    def sign = ctx.crypto().md5Sorted([b: 2, a: name, c: ''], ctx.secret('demo'))
                    def response = ctx.http().post(p.url).header('X-Sign', sign).json([name: p.names[name], times: p.times]).send()
                    ctx.log().info('status {}', response.status)
                    return response.status + ':' + ctx.json().readMap(response.body)['echo']
                }
            }
            """;

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withConfiguration(
                            AutoConfigurations.of(
                                    ScriptSourceAutoConfiguration.class,
                                    ScriptAutoConfiguration.class));

    @Test
    void staysInactiveWithoutSources() {
        runner.run(
                context -> assertThat(context).hasNotFailed().doesNotHaveBean(ScriptRuntime.class));
    }

    @Test
    void runsScriptFromDirectoryWithDefaultCapabilities(@TempDir Path root) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/echo",
                exchange -> {
                    String body =
                            new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                    String sign = exchange.getRequestHeaders().getFirst("X-Sign");
                    byte[] reply =
                            ("{\"echo\":\"" + body.replace("\"", "'") + sign + "\"}")
                                    .getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Location", "http://127.0.0.1/other");
                    exchange.sendResponseHeaders(302, reply.length);
                    exchange.getResponseBody().write(reply);
                    exchange.close();
                });
        server.start();
        try {
            Files.createDirectories(root.resolve("artifacts/greeter"));
            Files.createDirectories(root.resolve("bindings/demo.greet"));
            Files.writeString(root.resolve("artifacts/greeter/1.groovy"), SCRIPT);
            Files.writeString(
                    root.resolve("bindings/demo.greet/company=1.properties"),
                    "artifact=greeter\nversion=1\nsecrets=demo\nhosts=127.0.0.1\nparams={\"url\":\"http://127.0.0.1:"
                            + server.getAddress().getPort()
                            + "/echo\",\"names\":{\"tom\":\"Tom\"},\"times\":2}\n");
            runner.withBean(DefaultGreeter.class)
                    .withBean(MeterRegistry.class, SimpleMeterRegistry::new)
                    .withPropertyValues(
                            "app.script.location=" + root, "app.script.secrets.demo=s3cret")
                    .run(
                            context -> {
                                ScriptRuntime runtime = context.getBean(ScriptRuntime.class);
                                String sign = new DefaultScriptCrypto().md5Hex("a=tom&b=2s3cret");
                                assertThat(
                                                runtime.get(Greeter.class, Scope.of("company", 1))
                                                        .greet("tom"))
                                        .isEqualTo("302:{'name':'Tom','times':2}" + sign);
                                assertThat(
                                                runtime.get(Greeter.class, Scope.of("company", 2))
                                                        .greet("tom"))
                                        .isEqualTo("default tom");
                                assertThat(
                                                context.getBean(MeterRegistry.class)
                                                        .get("script.invocation")
                                                        .tags("point", "demo.greet", "outcome", "success")
                                                        .timer()
                                                        .count())
                                        .isEqualTo(1);
                            });
        } finally {
            server.stop(0);
        }
    }

    @Test
    void worksWithoutOptionalDependenciesAndBacksOffForBusinessBeans() {
        SecretProvider secrets = name -> "x";
        runner.withClassLoader(
                        new FilteredClassLoader(
                                ContextSnapshot.class, ErrorNotifier.class, MeterRegistry.class))
                .withBean(BindingSource.class, () -> (point, scope) -> null)
                .withBean(ArtifactSource.class, () -> (name, version) -> null)
                .withBean(SecretProvider.class, () -> secrets)
                .run(
                        context -> {
                            assertThat(context).hasSingleBean(ScriptRuntime.class);
                            assertThat(context).doesNotHaveBean(ScriptListener.class);
                            assertThat(context.getBean(SecretProvider.class)).isSameAs(secrets);
                        });
    }

    @Test
    void ignoresScriptProxyDeclaredAsBean() {
        runner.withBean(BindingSource.class, () -> (point, scope) -> null)
                .withBean(ArtifactSource.class, () -> (name, version) -> null)
                .withUserConfiguration(ProxyConfiguration.class)
                .run(
                        context -> {
                            assertThat(context).hasNotFailed();
                            assertThatThrownBy(() -> context.getBean(Greeter.class).greet("a"))
                                    .isInstanceOf(ScriptException.class)
                                    .hasMessageContaining("没有匹配的绑定");
                        });
    }

    @org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
    static class ProxyConfiguration {
        @org.springframework.context.annotation.Bean
        Greeter companyGreeter(ScriptRuntime runtime) {
            return runtime.get(Greeter.class, Scope.of("company", 1));
        }
    }

    @Test
    void notifiesCompileFailureWithoutSource() {
        ErrorNotifier notifier = Mockito.mock(ErrorNotifier.class);
        runner.withBean(ErrorNotifier.class, () -> notifier)
                .withBean(BindingSource.class, () -> (point, scope) -> new ScriptBinding("bad", "1"))
                .withBean(
                        ArtifactSource.class,
                        () -> (name, version) -> new ScriptArtifact(name, version, "secretSource("))
                .run(
                        context -> {
                            Greeter greeter =
                                    context.getBean(ScriptRuntime.class)
                                            .get(Greeter.class, Scope.of("company", 1));
                            assertThatThrownBy(() -> greeter.greet("a"))
                                    .isInstanceOf(ScriptException.class);
                            ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
                            Mockito.verify(notifier)
                                    .notifyMessage(Mockito.anyString(), message.capture());
                            assertThat(message.getValue())
                                    .contains("demo.greet", "bad:1")
                                    .doesNotContain("secretSource");
                        });
    }

    @Test
    void cryptoRoundTripsAndFailsLoudly() {
        ScriptCrypto crypto = new DefaultScriptCrypto();
        String key = Base64.getEncoder().encodeToString("0123456789abcdef".getBytes());
        assertThat(crypto.aesCbcDecrypt(crypto.aesCbcEncrypt("中文 a", key, key), key, key))
                .isEqualTo("中文 a");
        assertThat(crypto.aesEcbDecrypt(crypto.aesEcbEncrypt("中文", key), key)).isEqualTo("中文");
        var pair = RSAUtils.genKeyPair(2048);
        String publicKey = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
        String privateKey = Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
        assertThat(crypto.rsaVerify("a", crypto.rsaSign("a", privateKey), publicKey)).isTrue();
        assertThat(crypto.rsaDecrypt(crypto.rsaEncrypt("a", publicKey), privateKey)).isEqualTo("a");
        assertThat(crypto.md5Sorted(Map.of("b", 1, "a", 2), "&key=k"))
                .isEqualTo(crypto.md5Hex("a=2&b=1&key=k"));
        assertThatThrownBy(() -> crypto.aesEcbDecrypt("AAAA", key))
                .isInstanceOf(IllegalStateException.class);
    }
}
