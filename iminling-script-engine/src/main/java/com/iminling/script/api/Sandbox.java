package com.iminling.script.api;

/** 脚本编译限制，用于约束内部开发的误用，不是对抗恶意代码的安全边界。 */
public enum Sandbox {
    /** 强制静态编译，只能访问白名单内的类型和方法。 */
    STRICT,
    /** 允许动态类型，只拦截禁用清单中的类型和方法；动态调用可能绕过，防护明显弱于 STRICT。 */
    LENIENT
}
