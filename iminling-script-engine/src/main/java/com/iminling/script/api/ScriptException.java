package com.iminling.script.api;

/** 脚本无法得到正常结果。 */
public class ScriptException extends RuntimeException {
    /** 失败原因分类。 */
    public enum Reason {
        /** 没有匹配的绑定，也没有默认实现。 */
        NOT_BOUND,
        /** 读取绑定或制品失败，或制品不存在。 */
        LOAD,
        COMPILE,
        TIMEOUT,
        /** 执行线程与队列已占满，或运行时已关闭。 */
        REJECTED,
        /** 脚本执行时抛出异常。 */
        EXECUTION,
        /** 调用线程被中断。 */
        INTERRUPTED
    }

    private final Reason reason;

    public ScriptException(Reason reason, String message) {
        this(reason, message, null);
    }

    public ScriptException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
