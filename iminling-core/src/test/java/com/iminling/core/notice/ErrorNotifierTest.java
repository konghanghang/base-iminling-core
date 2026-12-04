package com.iminling.core.notice;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

class ErrorNotifierTest {
    private final List<String> sent = new ArrayList<>();

    private ErrorNotifier notifier(Duration window, String enable) {
        var environment =
                new MockEnvironment()
                        .withProperty("errorHandler.enable", enable)
                        .withProperty("error.notice.user", "u1,u2");
        return new ErrorNotifier(
                environment,
                List.of((user, content) -> sent.add(user + ":" + content)),
                Throwable::toString,
                window);
    }

    @Test
    void sendsToEveryRecipientOnlyWhenEnabled() {
        notifier(Duration.ZERO, "false").notify(null, new IllegalStateException("x"));
        assertTrue(sent.isEmpty());
        var notifier = notifier(Duration.ZERO, "true");
        notifier.notify("GET /a", new IllegalStateException("x"));
        notifier.notify("GET /a", new IllegalStateException("x"));
        assertEquals(4, sent.size());
        assertEquals("u1:GET /a\njava.lang.IllegalStateException: x", sent.get(0));
    }

    @Test
    void suppressesSameErrorWithinWindowAndReportsCountAfterwards() throws Exception {
        var notifier = notifier(Duration.ofMillis(200), "true");
        for (int i = 0; i < 3; i++) notifier.notify(null, sameError());
        notifier.notify(null, new IllegalArgumentException("other"));
        assertEquals(4, sent.size());
        Thread.sleep(250);
        notifier.notify(null, sameError());
        assertEquals(6, sent.size());
        assertTrue(sent.get(5).endsWith("上个抑制窗口内另有 2 次相同异常未通知"));
    }

    @Test
    void failedSendDoesNotOccupySuppressWindow() {
        var environment =
                new MockEnvironment()
                        .withProperty("errorHandler.enable", "true")
                        .withProperty("error.notice.user", "u1");
        int[] attempts = {0};
        var notifier =
                new ErrorNotifier(
                        environment,
                        List.of(
                                (user, content) -> {
                                    if (attempts[0]++ == 0) throw new IllegalStateException("down");
                                }),
                        Throwable::toString,
                        Duration.ofMinutes(1));
        assertThrows(IllegalStateException.class, () -> notifier.notify(null, sameError()));
        notifier.notify(null, sameError());
        notifier.notify(null, sameError());
        assertEquals(2, attempts[0]);
    }

    private static IllegalStateException sameError() {
        var error = new IllegalStateException("x");
        error.setStackTrace(
                new StackTraceElement[] {new StackTraceElement("com.example.Job", "run", "J", 1)});
        return error;
    }
}
