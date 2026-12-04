package com.iminling.script.engine;

import com.iminling.script.api.ScriptLog;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.helpers.MessageFormatter;

import java.util.regex.Pattern;

/** 脱敏手机号后输出，日志名称为 script.扩展点。 */
final class MaskingScriptLog implements ScriptLog {
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)");
    private final Logger logger;
    private final String prefix;

    MaskingScriptLog(String point, String script) {
        this.logger = LoggerFactory.getLogger("script." + point);
        this.prefix = "[" + script + "] ";
    }

    static String mask(String text) {
        return text == null ? null : PHONE.matcher(text).replaceAll("$1****$2");
    }

    @Override
    public void info(String format, Object... args) {
        if (logger.isInfoEnabled()) logger.info("{}", render(format, args));
    }

    @Override
    public void warn(String format, Object... args) {
        if (logger.isWarnEnabled()) logger.warn("{}", render(format, args));
    }

    @Override
    public void error(String format, Object... args) {
        if (logger.isErrorEnabled()) logger.error("{}", render(format, args));
    }

    private String render(String format, Object[] args) {
        // 最后一个参数为异常时 slf4j 会单独提取，这里将其转为文本以便脱敏
        Object[] values = args.clone();
        for (int i = 0; i < values.length; i++)
            if (values[i] instanceof Throwable error) values[i] = error.toString();
        return prefix + mask(MessageFormatter.arrayFormat(format, values).getMessage());
    }
}
