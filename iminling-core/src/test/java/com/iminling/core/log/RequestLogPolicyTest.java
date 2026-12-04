package com.iminling.core.log;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.util.List;

class RequestLogPolicyTest {
    @Test
    void defaultsMatchPreviousRules() {
        var policy = new RequestLogPolicy(new RequestLogProperties(), List.of());
        assertTrue(policy.shouldLog("post", "/api/items"));
        assertFalse(policy.shouldLog("PATCH", "/api/items"));
        assertFalse(policy.shouldLog("GET", "/actuator/health"));
        assertFalse(policy.shouldLog("GET", "/app.js"));
        assertTrue(policy.isIgnoredHeader("user-agent"));
        assertEquals("Bearer x", policy.headerValue("Authorization", "Bearer x"));
        assertEquals(500, policy.truncate("a".repeat(600)).length());
    }

    @Test
    void appliesConfiguredRules() {
        var properties = new RequestLogProperties();
        properties.setMethods(List.of("PATCH"));
        properties.setExcludePaths(List.of("/internal/**"));
        properties.setMaskHeaders(List.of("Authorization"));
        properties.setMaxBodyLength(3);
        var policy = new RequestLogPolicy(properties, List.of("X-Debug-Token"));
        assertTrue(policy.shouldLog("PATCH", "/actuator/health"));
        assertFalse(policy.shouldLog("PATCH", "/internal/x"));
        assertEquals("******", policy.headerValue("authorization", "Bearer x"));
        assertEquals("abc", policy.truncate("abcdef"));
        assertEquals("******", policy.headerValue("x-debug-token", "secret"));

        properties.setEnabled(false);
        assertFalse(new RequestLogPolicy(properties, List.of()).shouldLog("PATCH", "/api"));

        properties.setMaxBodyLength(-1);
        assertThrows(
                IllegalArgumentException.class, () -> new RequestLogPolicy(properties, List.of()));
    }
}
