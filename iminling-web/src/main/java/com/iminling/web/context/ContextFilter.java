package com.iminling.web.context;

import com.iminling.web.trace.TraceIds;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 从入站请求头建立上下文，请求结束后清理；排在请求日志过滤器之前。 */
public class ContextFilter extends OncePerRequestFilter implements Ordered {
    private final List<ContextPropagator> propagators;
    private final boolean mdc;

    public ContextFilter(List<ContextPropagator> propagators, boolean mdc) {
        this.propagators = List.copyOf(propagators);
        this.mdc = mdc;
    }

    @Override
    public int getOrder() {
        return -2;
    }

    // 返回被覆盖前的 MDC 值，结束时恢复，避免清掉外层设置的同名键
    private static Map<String, String> putMdc(Map<String, String> values) {
        Map<String, String> previous = new HashMap<>();
        values.forEach(
                (key, value) -> {
                    previous.put(key, MDC.get(key));
                    MDC.put(key, value);
                });
        return previous;
    }

    private static void restoreMdc(Map<String, String> previous) {
        previous.forEach(
                (key, value) -> {
                    if (value == null) MDC.remove(key);
                    else MDC.put(key, value);
                });
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Map<String, String> values = new LinkedHashMap<>();
        propagators.forEach(propagator -> propagator.extract(request::getHeader, values));
        ContextHolder.setAll(values);
        // 返回 traceId，便于调用方据此查询日志
        String traceId = values.get(TraceIds.HEADER);
        if (traceId != null) response.setHeader(TraceIds.HEADER, traceId);
        Map<String, String> previous = mdc ? putMdc(values) : Map.of();
        try {
            chain.doFilter(request, response);
        } finally {
            if (mdc) restoreMdc(previous);
            ContextHolder.clear();
        }
    }
}
