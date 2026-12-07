package com.iminling.rocketmq.context;

import static org.assertj.core.api.Assertions.*;

import com.iminling.web.context.ContextHolder;
import com.iminling.web.context.HeaderContextPropagator;

import org.apache.rocketmq.common.message.Message;
import org.apache.rocketmq.common.message.MessageExt;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

class ContextMqInterceptorTest {
    private final ContextMqInterceptor interceptor =
            new ContextMqInterceptor(
                    List.of(new HeaderContextPropagator(List.of("X-Route-Tag", "X-Tenant"))));

    @AfterEach
    void clear() {
        ContextHolder.clear();
    }

    @Test
    void carriesContextAcrossMessage() {
        ContextHolder.setAll(Map.of("X-Route-Tag", "gray", "X-Tenant", "a\u0001b", "Other", "x"));
        var message = new Message("order", "created", new byte[0]);
        interceptor.beforeSend(message);
        assertThat(message.getUserProperty("X-Route-Tag")).isEqualTo("gray");
        assertThat(message.getUserProperty("X-Tenant")).isNull();
        assertThat(message.getUserProperty("Other")).isNull();

        ContextHolder.clear();
        var received = new MessageExt();
        received.putUserProperty("X-Route-Tag", "gray");
        interceptor.beforeConsume(received);
        assertThat(ContextHolder.get("X-Route-Tag")).isEqualTo("gray");
        interceptor.afterConsume(received, null);
        assertThat(ContextHolder.getAll()).isEmpty();
    }

    @Test
    void messageWithoutContextLeavesThreadClean() {
        ContextHolder.put("X-Tenant", "stale");
        interceptor.beforeConsume(new MessageExt());
        assertThat(ContextHolder.getAll()).isEmpty();
    }
}
