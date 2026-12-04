package com.iminling.script.web;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import org.springframework.http.HttpHeaders;

import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 以脚本返回的查询参数和请求体替换原请求。 */
final class ScriptRequestWrapper extends HttpServletRequestWrapper {
    private static final String JSON = "application/json;charset=UTF-8";
    private final byte[] body;
    private final boolean replaced;
    private final String query;
    private final Map<String, String[]> parameters = new LinkedHashMap<>();
    private ServletInputStream input;
    private BufferedReader reader;

    /**
     * @param original 已读取的原请求体
     * @param text 新请求体，null 表示使用原请求体
     * @param query 新查询参数，null 表示使用原参数
     */
    ScriptRequestWrapper(
            HttpServletRequest request, byte[] original, String text, Map<String, ?> query) {
        super(request);
        this.replaced = text != null;
        this.body = replaced ? text.getBytes(StandardCharsets.UTF_8) : original;
        this.query = query == null ? request.getQueryString() : QueryParameters.format(query);
        QueryParameters.parse(this.query)
                .forEach((name, values) -> parameters.put(name, values.toArray(String[]::new)));
    }

    private Charset charset() {
        String name = getCharacterEncoding();
        return name == null ? StandardCharsets.UTF_8 : Charset.forName(name);
    }

    @Override
    public String getQueryString() {
        return query == null || query.isEmpty() ? null : query;
    }

    @Override
    public String getParameter(String name) {
        String[] values = parameters.get(name);
        return values == null ? null : values[0];
    }

    @Override
    public String[] getParameterValues(String name) {
        String[] values = parameters.get(name);
        return values == null ? null : values.clone();
    }

    @Override
    public Enumeration<String> getParameterNames() {
        return Collections.enumeration(parameters.keySet());
    }

    @Override
    public Map<String, String[]> getParameterMap() {
        return Collections.unmodifiableMap(parameters);
    }

    @Override
    public String getContentType() {
        return replaced ? JSON : super.getContentType();
    }

    @Override
    public String getCharacterEncoding() {
        return replaced ? "UTF-8" : super.getCharacterEncoding();
    }

    @Override
    public int getContentLength() {
        return body.length;
    }

    @Override
    public long getContentLengthLong() {
        return body.length;
    }

    @Override
    public String getHeader(String name) {
        if (HttpHeaders.CONTENT_TYPE.equalsIgnoreCase(name)) return getContentType();
        if (HttpHeaders.CONTENT_LENGTH.equalsIgnoreCase(name)) return String.valueOf(body.length);
        return HttpHeaders.TRANSFER_ENCODING.equalsIgnoreCase(name) ? null : super.getHeader(name);
    }

    @Override
    public Enumeration<String> getHeaders(String name) {
        if (!isRewritten(name)) return super.getHeaders(name);
        String value = getHeader(name);
        return value == null
                ? Collections.emptyEnumeration()
                : Collections.enumeration(List.of(value));
    }

    @Override
    public int getIntHeader(String name) {
        return HttpHeaders.CONTENT_LENGTH.equalsIgnoreCase(name)
                ? body.length
                : super.getIntHeader(name);
    }

    @Override
    public Enumeration<String> getHeaderNames() {
        List<String> names = new ArrayList<>();
        for (String name : Collections.list(super.getHeaderNames()))
            if (!isRewritten(name)) names.add(name);
        names.add(HttpHeaders.CONTENT_LENGTH);
        if (getContentType() != null) names.add(HttpHeaders.CONTENT_TYPE);
        return Collections.enumeration(names);
    }

    private static boolean isRewritten(String name) {
        return HttpHeaders.CONTENT_TYPE.equalsIgnoreCase(name)
                || HttpHeaders.CONTENT_LENGTH.equalsIgnoreCase(name)
                || HttpHeaders.TRANSFER_ENCODING.equalsIgnoreCase(name);
    }

    @Override
    public ServletInputStream getInputStream() {
        if (input == null) input = new BodyInputStream(body);
        return input;
    }

    @Override
    public BufferedReader getReader() {
        if (reader == null)
            reader = new BufferedReader(new InputStreamReader(getInputStream(), charset()));
        return reader;
    }

    private static final class BodyInputStream extends ServletInputStream {
        private final ByteArrayInputStream source;

        private BodyInputStream(byte[] body) {
            this.source = new ByteArrayInputStream(body);
        }

        @Override
        public int read() {
            return source.read();
        }

        @Override
        public int read(byte[] target, int offset, int length) {
            return source.read(target, offset, length);
        }

        @Override
        public boolean isFinished() {
            return source.available() == 0;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener listener) {
            throw new UnsupportedOperationException("请求体已缓存，不支持异步读取");
        }
    }
}
