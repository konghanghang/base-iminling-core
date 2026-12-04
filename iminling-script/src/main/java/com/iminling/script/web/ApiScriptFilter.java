package com.iminling.script.web;

import com.iminling.common.json.JsonUtil;
import com.iminling.script.api.Scope;
import com.iminling.script.api.ScriptException;
import com.iminling.script.engine.ScriptRuntime;
import com.iminling.web.config.value.ResultModel;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BiConsumer;

/** 客户请求存在绑定脚本时，在参数绑定之前改写请求，并按需改写 JSON 响应；其余请求按原流程处理。 */
public class ApiScriptFilter extends OncePerRequestFilter implements Ordered {
    private static final Logger LOG = LoggerFactory.getLogger(ApiScriptFilter.class);
    private static final String EXCHANGE = ApiScriptFilter.class.getName() + ".exchange";
    private final ScriptRuntime runtime;
    private final ApiCustomerResolver customers;
    private final ApiMatcher matcher;
    private final ScriptApiProperties properties;
    private final String internalHeader;
    private final BiConsumer<String, String> notifier;

    /**
     * @param notifier 接收抑制标识和通知内容
     */
    ApiScriptFilter(
            ScriptRuntime runtime,
            ApiCustomerResolver customers,
            ApiMatcher matcher,
            ScriptApiProperties properties,
            String internalHeader,
            BiConsumer<String, String> notifier) {
        this.runtime = runtime;
        this.customers = customers;
        this.matcher = matcher;
        this.properties = properties;
        this.internalHeader = internalHeader;
        this.notifier = notifier;
    }

    @Override
    public int getOrder() {
        return properties.getOrder();
    }

    // 异步接口在再次分派时才写出响应
    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (isAsyncDispatch(request)) {
            chain.doFilter(request, response);
            if (request.getAttribute(EXCHANGE) instanceof Exchange exchange)
                finish(request, exchange);
            return;
        }
        Target target = null;
        ApiScript script = null;
        try {
            target = resolve(request);
            if (target != null)
                script =
                        runtime.findBound(
                                        ApiScript.class,
                                        Scope.of(ApiScript.API, target.api)
                                                .and(ApiScript.CUSTOMER, target.customer))
                                .orElse(null);
        } catch (ScriptException error) {
            fail(response, target, "加载", error);
            return;
        }
        if (script == null) chain.doFilter(request, response);
        else handle(request, response, chain, target, script);
    }

    /** 返回 null 表示不需要脚本处理。 */
    private Target resolve(HttpServletRequest request) {
        if (request.getHeader(internalHeader) != null
                || HttpMethod.OPTIONS.matches(request.getMethod())
                || isUnsupported(request.getContentType())) return null;
        Map<String, List<String>> query;
        try {
            query = QueryParameters.parse(request.getQueryString());
        } catch (IllegalArgumentException error) {
            return null;
        }
        // 出现不同的 appKey 时，脚本与后续流程可能识别成不同客户，交给默认验签处理
        Set<String> appKeys =
                new HashSet<>(query.getOrDefault(properties.getAppKeyParam(), List.of()));
        appKeys.addAll(Collections.list(request.getHeaders(properties.getAppKeyHeader())));
        if (appKeys.size() != 1) return null;
        String appKey = appKeys.iterator().next();
        if (appKey.isBlank()) return null;
        String api = matcher.match(request);
        if (api == null) return null;
        String customer = customers.resolve(appKey);
        return customer == null ? null : new Target(api, appKey, customer, query);
    }

    // 表单请求体会被容器或日志过滤器提前读取，脚本拿不到原文
    private static boolean isUnsupported(String type) {
        if (type == null) return false;
        String value = type.toLowerCase(Locale.ROOT);
        return value.startsWith("multipart/")
                || value.startsWith("application/octet-stream")
                || value.startsWith("application/x-www-form-urlencoded");
    }

    private void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain chain,
            Target target,
            ApiScript script)
            throws ServletException, IOException {
        int limit = (int) Math.min(properties.getMaxBodySize().toBytes(), Integer.MAX_VALUE - 8);
        byte[] body = request.getInputStream().readNBytes(limit + 1);
        if (body.length > limit) {
            write(response, 413, JsonUtil.obj2Str(ResultModel.fail("请求体过大", 413)));
            return;
        }
        ApiRequest original = describe(request, target, body);
        ApiRequestResult result;
        HttpServletRequest wrapped;
        try {
            result = script.handleRequest(original);
            if (result == null)
                throw new ScriptException(ScriptException.Reason.EXECUTION, "请求脚本没有返回结果");
            if (result.getRejectStatus() != null) {
                write(response, result.getRejectStatus(), result.getBody());
                return;
            }
            wrapped = new ScriptRequestWrapper(request, body, result.getBody(), result.getQuery());
        } catch (ScriptException error) {
            fail(response, target, "请求", error);
            return;
        }
        ApiScriptRequests.mark(wrapped, target.customer, result.isVerified());
        if (!ScriptRuntime.isImplemented(script, "handleResponse", ApiResponse.class)) {
            chain.doFilter(wrapped, response);
            return;
        }
        Exchange exchange =
                new Exchange(target, script, original, new ScriptResponseWrapper(response));
        wrapped.setAttribute(EXCHANGE, exchange);
        chain.doFilter(wrapped, exchange.response);
        finish(wrapped, exchange);
    }

    private static ApiRequest describe(HttpServletRequest request, Target target, byte[] body) {
        Map<String, String> headers = new HashMap<>();
        for (String name : Collections.list(request.getHeaderNames()))
            headers.put(name, request.getHeader(name));
        String encoding = request.getCharacterEncoding();
        Charset charset = encoding == null ? StandardCharsets.UTF_8 : Charset.forName(encoding);
        return new ApiRequest(
                request.getMethod(),
                target.api,
                request.getRequestURI(),
                target.appKey,
                target.customer,
                headers,
                target.query,
                new String(body, charset));
    }

    private void finish(HttpServletRequest request, Exchange exchange) throws IOException {
        if (isAsyncStarted(request)) return;
        request.removeAttribute(EXCHANGE);
        ScriptResponseWrapper buffered = exchange.response;
        if (!buffered.isBuffered()) return;
        HttpServletResponse response = (HttpServletResponse) buffered.getResponse();
        byte[] body = buffered.getBody();
        // 重定向、无内容和 HEAD 响应没有可改写的正文
        if (body.length == 0) return;
        ApiResponseResult result;
        try {
            result =
                    exchange.script.handleResponse(
                            new ApiResponse(
                                    exchange.request,
                                    response.getStatus(),
                                    new String(body, buffered.bodyCharset())));
            if (result == null)
                throw new ScriptException(ScriptException.Reason.EXECUTION, "响应脚本没有返回结果");
        } catch (ScriptException error) {
            fail(response, exchange.target, "响应", error);
            return;
        }
        if (result.getStatus() != null) response.setStatus(result.getStatus());
        result.getHeaders().forEach(response::setHeader);
        if (result.getContentType() != null) response.setContentType(result.getContentType());
        if (result.getBody() != null) {
            body = result.getBody().getBytes(StandardCharsets.UTF_8);
            response.setCharacterEncoding("UTF-8");
        }
        response.setContentLength(body.length);
        response.getOutputStream().write(body);
    }

    private void fail(
            HttpServletResponse response, Target target, String stage, ScriptException error)
            throws IOException {
        LOG.error(
                "接口脚本处理失败, 阶段:{}, 接口:{}, 客户:{}, 原因:{}, {}",
                stage,
                target.api,
                target.customer,
                error.getReason(),
                ScriptRuntime.describe(error));
        if (properties.isNotice()) {
            String message =
                    "接口脚本处理失败\n阶段: " + stage + "\n接口: " + target.api + "\n客户: "
                            + target.customer + "\n原因: " + error.getReason() + "\n详情见应用日志";
            try {
                notifier.accept(
                        "script-api:" + target.api + ":" + target.customer + ":" + error.getReason(),
                        message);
            } catch (RuntimeException noticeError) {
                LOG.warn("接口脚本失败通知发送失败", noticeError);
            }
        }
        write(response, 500, JsonUtil.obj2Str(ResultModel.fail()));
    }

    private static void write(HttpServletResponse response, int status, String body)
            throws IOException {
        byte[] content = body.getBytes(StandardCharsets.UTF_8);
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.setContentLength(content.length);
        response.getOutputStream().write(content);
    }

    private record Target(
            String api, String appKey, String customer, Map<String, List<String>> query) {}

    private record Exchange(
            Target target, ApiScript script, ApiRequest request, ScriptResponseWrapper response) {}
}
