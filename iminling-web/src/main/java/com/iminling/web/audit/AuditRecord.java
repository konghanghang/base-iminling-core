package com.iminling.web.audit;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 一条审计日志。
 *
 * @param target 操作对象，未指定或取值失败时为 null
 * @param details 注解指定及业务补充的字段
 * @param operator 操作人，无法确定时为 null
 * @param ip 请求 IP，非 HTTP 请求时为 null
 * @param uri 请求地址，不含查询参数；非 HTTP 请求时为 null
 * @param httpMethod 请求方法，非 HTTP 请求时为 null
 * @param error 失败原因：业务异常为其消息，其他异常只记录类名；成功时为 null
 * @param time 操作开始时间
 */
public record AuditRecord(
        String module,
        String action,
        String target,
        Map<String, String> details,
        AuditOperator operator,
        String ip,
        String uri,
        String httpMethod,
        boolean success,
        String error,
        LocalDateTime time,
        long costMillis) {}
