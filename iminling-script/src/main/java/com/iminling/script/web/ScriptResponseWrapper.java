package com.iminling.script.web;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;

import org.springframework.http.HttpHeaders;

import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** 缓存 JSON 和文本响应供脚本改写；其他类型在首次写出时直接输出，不影响下载和流式响应。 */
final class ScriptResponseWrapper extends HttpServletResponseWrapper {
    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    private final ServletOutputStream stream = new SwitchingStream();
    private Boolean direct;
    private long contentLength = -1;
    private PrintWriter writer;

    ScriptResponseWrapper(HttpServletResponse response) {
        super(response);
    }

    /** 响应已直接输出，或由容器处理错误页时返回 false。 */
    boolean isBuffered() {
        if (writer != null) writer.flush();
        return !Boolean.TRUE.equals(direct) && !getResponse().isCommitted();
    }

    byte[] getBody() {
        return buffer.toByteArray();
    }

    // 响应未声明字符集时，JSON 按 UTF-8 解释
    Charset bodyCharset() {
        String type = getContentType();
        return type != null && type.toLowerCase(Locale.ROOT).contains("charset=")
                ? Charset.forName(getCharacterEncoding())
                : StandardCharsets.UTF_8;
    }

    private boolean isDirect() {
        if (direct == null) {
            direct = !isText(getContentType()) || isAttachment();
            if (direct && contentLength >= 0) super.setContentLengthLong(contentLength);
        }
        return direct;
    }

    // Spring 会给路径带扩展名的 JSON 响应添加 inline，不属于下载
    private boolean isAttachment() {
        String value = getHeader(HttpHeaders.CONTENT_DISPOSITION);
        return value != null && value.toLowerCase(Locale.ROOT).startsWith("attachment");
    }

    private static boolean isText(String type) {
        if (type == null) return true;
        String value = type.toLowerCase(Locale.ROOT).split(";")[0].trim();
        return value.equals("application/json")
                || value.equals("text/plain")
                || value.endsWith("+json") && !value.contains("stream");
    }

    @Override
    public ServletOutputStream getOutputStream() {
        return stream;
    }

    @Override
    public PrintWriter getWriter() {
        if (writer == null)
            writer = new PrintWriter(new OutputStreamWriter(stream, bodyCharset()));
        return writer;
    }

    @Override
    public void flushBuffer() throws IOException {
        if (writer != null) writer.flush();
        if (isDirect()) super.flushBuffer();
    }

    @Override
    public void resetBuffer() {
        super.resetBuffer();
        buffer.reset();
        direct = null;
    }

    @Override
    public void reset() {
        super.reset();
        buffer.reset();
        direct = null;
        contentLength = -1;
    }

    @Override
    public void setContentLength(int length) {
        setContentLengthLong(length);
    }

    // 改写后长度会变化，只有直接输出时才写入
    @Override
    public void setContentLengthLong(long length) {
        if (Boolean.TRUE.equals(direct)) super.setContentLengthLong(length);
        else contentLength = length;
    }

    @Override
    public void setHeader(String name, String value) {
        if (isContentLength(name) && value != null) setContentLengthLong(Long.parseLong(value));
        else super.setHeader(name, value);
    }

    @Override
    public void addHeader(String name, String value) {
        if (isContentLength(name)) setHeader(name, value);
        else super.addHeader(name, value);
    }

    @Override
    public void setIntHeader(String name, int value) {
        if (isContentLength(name)) setContentLengthLong(value);
        else super.setIntHeader(name, value);
    }

    @Override
    public void addIntHeader(String name, int value) {
        if (isContentLength(name)) setContentLengthLong(value);
        else super.addIntHeader(name, value);
    }

    private static boolean isContentLength(String name) {
        return HttpHeaders.CONTENT_LENGTH.equalsIgnoreCase(name);
    }

    private final class SwitchingStream extends ServletOutputStream {
        @Override
        public void write(int value) throws IOException {
            if (isDirect()) getResponse().getOutputStream().write(value);
            else buffer.write(value);
        }

        @Override
        public void write(byte[] source, int offset, int length) throws IOException {
            if (isDirect()) getResponse().getOutputStream().write(source, offset, length);
            else buffer.write(source, offset, length);
        }

        @Override
        public void flush() throws IOException {
            if (isDirect()) getResponse().getOutputStream().flush();
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setWriteListener(WriteListener listener) {
            throw new UnsupportedOperationException("脚本处理的响应不支持异步写出");
        }
    }
}
