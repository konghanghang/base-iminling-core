package com.iminling.core.log;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.StackTraceElementProxy;
import ch.qos.logback.classic.pattern.ThrowableHandlingConverter;
import ch.qos.logback.core.CoreConstants;

import com.iminling.common.exception.StackTraceFilter;

import java.util.List;

/**
 * logback 异常精简输出，转换参数为始终保留的类名前缀，例如 {@code %simpleEx{com.example}}。
 *
 * <p>需在 logback 配置中以 conversionRule 显式注册，默认日志格式不受影响。
 */
public class SimplifiedThrowableConverter extends ThrowableHandlingConverter {
    private StackTraceFilter filter = StackTraceFilter.defaults(List.of());

    @Override
    public void start() {
        List<String> options = getOptionList();
        if (options != null) filter = StackTraceFilter.defaults(options);
        super.start();
    }

    @Override
    public String convert(ILoggingEvent event) {
        IThrowableProxy proxy = event.getThrowableProxy();
        if (proxy == null) return CoreConstants.EMPTY_STRING;
        StringBuilder out = new StringBuilder();
        String prefix = "";
        for (IThrowableProxy current = proxy; current != null; current = current.getCause()) {
            out.append(prefix)
                    .append(current.getClassName())
                    .append(": ")
                    .append(current.getMessage())
                    .append(CoreConstants.LINE_SEPARATOR);
            appendFrames(out, current.getStackTraceElementProxyArray());
            if (current.isCyclic()) break;
            prefix = "Caused by: ";
        }
        return out.toString();
    }

    private void appendFrames(StringBuilder out, StackTraceElementProxy[] frames) {
        int omitted = 0;
        for (int i = 0; i < frames.length; i++) {
            StackTraceElement frame = frames[i].getStackTraceElement();
            if (filter.keep(i, frame.getClassName()))
                out.append("\tat ").append(frame).append(CoreConstants.LINE_SEPARATOR);
            else omitted++;
        }
        if (omitted > 0)
            out.append("\t... ")
                    .append(omitted)
                    .append(" frames omitted")
                    .append(CoreConstants.LINE_SEPARATOR);
    }
}
