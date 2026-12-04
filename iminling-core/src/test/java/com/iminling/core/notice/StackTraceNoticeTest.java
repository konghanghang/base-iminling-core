package com.iminling.core.notice;

import static org.junit.jupiter.api.Assertions.*;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;

import com.iminling.core.config.exception.GlobalSpringErrorHandler;
import com.iminling.core.log.SimplifiedThrowableConverter;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

class StackTraceNoticeTest {
    private static RuntimeException error() {
        var error = new RuntimeException("boom");
        error.setStackTrace(
                new StackTraceElement[] {
                    new StackTraceElement("com.example.Job", "run", "Job.java", 1),
                    new StackTraceElement("org.springframework.scheduling.Runner", "run", "R.java", 2)
                });
        return error;
    }

    private static List<String> notify(StackTraceProperties properties) {
        var environment =
                new MockEnvironment()
                        .withProperty("errorHandler.enable", "true")
                        .withProperty("error.notice.user", "u1");
        List<String> sent = new ArrayList<>();
        var notifier =
                new ErrorNotifier(
                        environment,
                        List.of((user, content) -> sent.add(content)),
                        properties.renderer(),
                        Duration.ZERO);
        new GlobalSpringErrorHandler(notifier).handleError(error());
        return sent;
    }

    @Test
    void schedulerNoticeKeepsFullStackByDefault() {
        assertTrue(notify(new StackTraceProperties()).get(0).contains("scheduling.Runner"));
    }

    @Test
    void schedulerNoticeUsesSimplifiedStackWhenEnabled() {
        var properties = new StackTraceProperties();
        properties.setEnabled(true);
        String content = notify(properties).get(0);
        assertTrue(content.contains("com.example.Job"));
        assertFalse(content.contains("scheduling.Runner"));
    }

    @Test
    void logbackConverterOmitsFrameworkFrames() {
        var context = new LoggerContext();
        var converter = new SimplifiedThrowableConverter();
        converter.setContext(context);
        converter.setOptionList(List.of("com.example."));
        converter.start();
        var event =
                new LoggingEvent(
                        "x", context.getLogger("test"), Level.ERROR, "failed", error(), null);
        String text = converter.convert(event);
        assertTrue(text.startsWith("java.lang.RuntimeException: boom"));
        assertTrue(text.contains("com.example.Job"));
        assertTrue(text.contains("1 frames omitted"));
    }
}
