package com.iminling.web.audit;

import java.lang.annotation.*;

/**
 * 方法结束后记录一条审计日志，成功和失败都会记录。
 *
 * <p>应标注在 Controller 或最外层 Service 方法上，保证记录时事务已提交或回滚。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Audit {
    /** 所属模块。 */
    String module() default "";

    /** 操作名称。 */
    String action();

    /** 操作对象，SpEL，可用 #参数名 和 #result（返回值）。 */
    String target() default "";

    /** 需要记录的字段，每项一个 SpEL，去掉开头的 # 作为字段名；未列出的参数不记录。 */
    String[] fields() default {};
}
