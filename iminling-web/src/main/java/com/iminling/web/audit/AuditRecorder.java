package com.iminling.web.audit;

/** 审计日志的输出方式，可注册多个；在业务线程中同步调用，抛出的异常不影响业务。 */
@FunctionalInterface
public interface AuditRecorder {
    void record(AuditRecord record) throws Exception;
}
