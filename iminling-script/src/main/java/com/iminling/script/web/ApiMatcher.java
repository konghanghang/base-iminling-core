package com.iminling.script.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import org.springframework.http.HttpHeaders;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;

import java.util.*;
import java.util.function.Supplier;

/** 在进入 DispatcherServlet 之前确定请求对应的 controller 接口。 */
final class ApiMatcher {
    private final Supplier<RequestMappingHandlerMapping> mapping;

    ApiMatcher(Supplier<RequestMappingHandlerMapping> mapping) {
        this.mapping = mapping;
    }

    /** 返回“方法 路径模板”，没有匹配的 controller 时返回 null。 */
    String match(HttpServletRequest request) {
        LookupRequest lookup = new LookupRequest(request);
        try {
            ServletRequestPathUtils.parseAndCache(lookup);
            HandlerExecutionChain chain = mapping.get().getHandler(lookup);
            if (chain == null || !(chain.getHandler() instanceof HandlerMethod)) return null;
            Object pattern = lookup.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            return pattern == null ? null : request.getMethod() + " " + pattern;
        } catch (Exception error) {
            // 方法或类型不匹配等错误由后续 DispatcherServlet 按原流程处理
            return null;
        }
    }

    /** 隔离匹配过程写入的属性；客户可能以其他类型发送加密内容，匹配时按 JSON 处理。 */
    private static final class LookupRequest extends HttpServletRequestWrapper {
        private final Map<String, Object> attributes = new HashMap<>();

        private LookupRequest(HttpServletRequest request) {
            super(request);
        }

        @Override
        public Object getAttribute(String name) {
            return attributes.containsKey(name) ? attributes.get(name) : super.getAttribute(name);
        }

        @Override
        public void setAttribute(String name, Object value) {
            attributes.put(name, value);
        }

        @Override
        public void removeAttribute(String name) {
            attributes.put(name, null);
        }

        @Override
        public String getContentType() {
            return "application/json";
        }

        @Override
        public String getHeader(String name) {
            return HttpHeaders.CONTENT_TYPE.equalsIgnoreCase(name)
                    ? getContentType()
                    : super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            return HttpHeaders.CONTENT_TYPE.equalsIgnoreCase(name)
                    ? Collections.enumeration(List.of(getContentType()))
                    : super.getHeaders(name);
        }
    }
}
