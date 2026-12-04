package com.iminling.script.api;

import java.lang.annotation.*;

/** 声明可由脚本实现的扩展点接口，超时、失败策略和脚本权限都是契约的一部分。 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ExtensionPoint {
    /** 全局唯一名称，只能包含字母、数字、点、下划线和连字符。 */
    String name();

    /** 单次调用的总时长上限，包含排队时间；格式为数字加 ms、s 或 m。 */
    String timeout() default "2s";

    FailurePolicy failure() default FailurePolicy.FAIL;

    /**
     * 绑定维度，从最具体到最宽泛。查找时依次去掉最前面的维度，例如 {task, company} 先查 task + company，再查 company。
     */
    String[] scopes() default {};

    /** 脚本可使用的受控能力，未声明的能力调用时抛出异常。 */
    Capability[] capabilities() default {};

    /** 除默认白名单和接口方法直接使用的类型外，额外允许脚本访问的包，不包含子包。 */
    String[] allowedPackages() default {};

    Sandbox sandbox() default Sandbox.STRICT;

    /**
     * 限制单个维度值占用的维度名称，例如按客户隔离；为空时不限制。
     *
     * <p>同一个值同时执行和排队的调用数不超过线程数乘以占用比例，比例默认 0.5，可在运行时配置中调整。
     */
    String isolateBy() default "";

    /** 同时执行的最大线程数。 */
    int maxConcurrency() default 16;

    /** 等待队列长度，0 表示不排队；线程与队列都占满时按失败策略处理。 */
    int queueCapacity() default 64;
}
