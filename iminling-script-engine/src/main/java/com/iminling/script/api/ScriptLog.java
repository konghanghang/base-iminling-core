package com.iminling.script.api;

/** 脚本日志，占位符为 {}。 */
public interface ScriptLog {
    void info(String format, Object... args);

    void warn(String format, Object... args);

    void error(String format, Object... args);
}
