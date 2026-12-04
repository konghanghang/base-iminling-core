package com.iminling.script.api;

/** 脚本加载、执行失败、超时或被拒绝时的处理方式。 */
public enum FailurePolicy {
    /** 抛出 {@link ScriptException}。 */
    FAIL,
    /** 调用宿主注册的默认实现。 */
    USE_DEFAULT,
    /** 返回空结果：集合、Map 和 Optional 为空对象，基本类型为零值，其余为 null。 */
    SKIP
}
