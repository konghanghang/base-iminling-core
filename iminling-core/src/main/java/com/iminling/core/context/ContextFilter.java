package com.iminling.core.context;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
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

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Map<String, String> values = new LinkedHashMap<>();
        propagators.forEach(propagator -> propagator.extract(request::getHeader, values));
        ContextHolder.setAll(values);
        if (mdc) values.forEach(MDC::put);
        try {
            chain.doFilter(request, response);
        } finally {
            if (mdc) values.keySet().forEach(MDC::remove);
            ContextHolder.clear();
        }
    }
}
