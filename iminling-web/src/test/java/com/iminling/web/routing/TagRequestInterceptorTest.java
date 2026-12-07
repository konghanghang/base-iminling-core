package com.iminling.web.routing;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.iminling.web.context.ContextHolder;

import feign.RequestTemplate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.client.serviceregistry.Registration;

import java.util.Collection;
import java.util.Map;

class TagRequestInterceptorTest {
    private static final String HEADER = "X-Route-Tag";

    @AfterEach
    void clear() {
        ContextHolder.clear();
    }

    private static Collection<String> apply(TagRequestInterceptor interceptor, RequestTemplate template) {
        interceptor.apply(template);
        return template.headers().get(HEADER);
    }

    @Test
    void requestTagTakesPrecedenceOverOwnTag() {
        var interceptor = new TagRequestInterceptor(HEADER, () -> "gray");
        assertThat(apply(interceptor, new RequestTemplate())).containsExactly("gray");
        ContextHolder.put(HEADER, "blue");
        assertThat(apply(interceptor, new RequestTemplate())).containsExactly("blue");
        assertThat(apply(interceptor, new RequestTemplate().header(HEADER, "red")))
                .containsExactly("red");
    }

    @Test
    void sendsNothingWithoutValidTag() {
        assertThat(apply(new TagRequestInterceptor(HEADER, () -> null), new RequestTemplate()))
                .isNull();
        ContextHolder.put(HEADER, "{bad}");
        assertThat(apply(new TagRequestInterceptor(HEADER, () -> null), new RequestTemplate()))
                .isNull();
    }

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(TagRoutingAutoConfiguration.class))
                    .withPropertyValues("app.tag-routing.enabled=true", "app.context.enabled=true");

    @Test
    void ownTagComesFromRegistrationMetadata() {
        Registration registration = mock(Registration.class);
        when(registration.getMetadata()).thenReturn(Map.of("tag", "gray"));
        runner.withBean(Registration.class, () -> registration)
                .run(
                        context ->
                                assertThat(
                                                apply(
                                                        context.getBean(TagRequestInterceptor.class),
                                                        new RequestTemplate()))
                                        .containsExactly("gray"));
    }

    @Test
    void untaggedWithoutRegistration() {
        runner.run(
                context ->
                        assertThat(
                                        apply(
                                                context.getBean(TagRequestInterceptor.class),
                                                new RequestTemplate()))
                                .isNull());
    }
}
