package com.iminling.script.api;

import java.time.Clock;

/** 脚本使用平台能力的唯一入口，由脚本类的构造方法接收，仅在本次调用内有效。 */
public interface ScriptContext {
    /** 将绑定参数转换为指定类型，未配置参数时按空对象处理。 */
    <T> T params(Class<T> type);

    /** 读取绑定中声明过的密钥。 */
    String secret(String name);

    /** 只能访问绑定声明的主机。 */
    ScriptHttp http();

    ScriptCrypto crypto();

    /** 按扩展点与绑定范围隔离的缓存。 */
    ScriptCache cache();

    ScriptJson json();

    Clock clock();

    /** 输出时脱敏手机号。 */
    ScriptLog log();
}
