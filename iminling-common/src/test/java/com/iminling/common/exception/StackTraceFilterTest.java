package com.iminling.common.exception;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.util.List;

class StackTraceFilterTest {
    private static StackTraceElement frame(String type) {
        return new StackTraceElement(type, "run", "X.java", 1);
    }

    private static RuntimeException error(String message, StackTraceElement... frames) {
        var error = new RuntimeException(message);
        error.setStackTrace(frames);
        return error;
    }

    @Test
    void keepsFirstFrameIncludesAndUnmatchedFrames() {
        var cause =
                error(
                        "root",
                        frame("org.springframework.jdbc.Template"),
                        frame("com.example.Dao"));
        var top =
                error(
                        "top",
                        frame("com.example.Service"),
                        frame("org.springframework.aop.Proxy"),
                        frame("org.springframework.example.Bridge"),
                        frame("org.other.Lib"));
        top.initCause(cause);
        String text =
                new StackTraceFilter(
                                List.of("org.springframework.example."),
                                List.of("org.springframework."),
                                0)
                        .render(top);
        assertTrue(text.startsWith("java.lang.RuntimeException: top\n\tat com.example.Service"));
        assertFalse(text.contains("aop.Proxy"));
        assertTrue(text.contains("org.springframework.example.Bridge"));
        assertTrue(text.contains("org.other.Lib"));
        assertTrue(text.contains("Caused by: java.lang.RuntimeException: root\n\tat org.springframework.jdbc.Template"));
        assertTrue(text.contains("com.example.Dao"));
        assertEquals(2, text.split("frames omitted", -1).length);
    }

    @Test
    void limitsFramesPerThrowable() {
        var error = error("x", frame("a.A"), frame("b.B"), frame("c.C"));
        String text = new StackTraceFilter(List.of(), List.of(), 2).render(error);
        assertTrue(text.contains("b.B"));
        assertFalse(text.contains("c.C"));
        assertTrue(text.contains("\t... 1 frames omitted"));
    }
}
