package com.iminling.web.audit;

import com.iminling.web.exception.AuthorizeException;
import com.iminling.web.exception.BizException;
import com.iminling.web.log.ClientInfo;
import com.iminling.web.util.ThreadContext;

import jakarta.servlet.http.HttpServletRequest;

import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.Expression;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/** 处理 {@link Audit} 注解，审计过程中的异常只写日志。 */
public class AuditInterceptor implements MethodInterceptor {
    private static final Logger LOG = LoggerFactory.getLogger(AuditInterceptor.class);

    private final ObjectProvider<AuditRecorder> recorders;
    private final ObjectProvider<AuditOperatorProvider> operators;
    private final SpelExpressionParser parser = new SpelExpressionParser();
    private final ParameterNameDiscoverer names = new DefaultParameterNameDiscoverer();
    private final Map<String, Expression> expressions = new ConcurrentHashMap<>();

    public AuditInterceptor(
            ObjectProvider<AuditRecorder> recorders,
            ObjectProvider<AuditOperatorProvider> operators) {
        this.recorders = recorders;
        this.operators = operators;
    }

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        Method method =
                AopUtils.getMostSpecificMethod(
                        invocation.getMethod(), AopUtils.getTargetClass(invocation.getThis()));
        Audit audit = AnnotatedElementUtils.findMergedAnnotation(method, Audit.class);
        if (audit == null) return invocation.proceed();
        LocalDateTime time = LocalDateTime.now();
        long start = System.nanoTime();
        Map<String, String> outer = AuditDetails.begin();
        Object result = null;
        Throwable error = null;
        try {
            result = invocation.proceed();
            return result;
        } catch (Throwable failure) {
            error = failure;
            throw failure;
        } finally {
            long cost = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            Map<String, String> details = AuditDetails.end(outer);
            try {
                var context =
                        new MethodBasedEvaluationContext(
                                null, method, invocation.getArguments(), names);
                context.setVariable("result", result);
                record(audit, context, details, error, time, cost);
            } catch (Exception failure) {
                LOG.error("审计日志记录失败, method:{}", method, failure);
            }
        }
    }

    private void record(
            Audit audit,
            EvaluationContext context,
            Map<String, String> details,
            Throwable error,
            LocalDateTime time,
            long cost) {
        boolean success = error == null;
        for (String field : audit.fields())
            details.put(
                    field.startsWith("#") ? field.substring(1) : field,
                    evaluate(field, context, success));
        ClientInfo client = ThreadContext.getClientInfo();
        HttpServletRequest request =
                RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes servlet
                        ? servlet.getRequest()
                        : null;
        AuditRecord record =
                new AuditRecord(
                        audit.module(),
                        audit.action(),
                        audit.target().isEmpty()
                                ? null
                                : evaluate(audit.target(), context, success),
                        Collections.unmodifiableMap(details),
                        operator(),
                        client == null ? null : client.getRequestIp(),
                        request == null ? null : request.getRequestURI(),
                        request == null ? null : request.getMethod(),
                        success,
                        reason(error),
                        time,
                        cost);
        recorders.orderedStream().forEach(recorder -> write(recorder, record));
    }

    private void write(AuditRecorder recorder, AuditRecord record) {
        try {
            recorder.record(record);
        } catch (Exception error) {
            LOG.error(
                    "审计日志写入失败, recorder:{}, module:{}, action:{}, target:{}",
                    recorder.getClass().getName(),
                    record.module(),
                    record.action(),
                    record.target(),
                    error);
        }
    }

    private AuditOperator operator() {
        try {
            AuditOperatorProvider provider = operators.getIfAvailable();
            return provider == null ? null : provider.current();
        } catch (RuntimeException error) {
            LOG.warn("审计日志获取操作人失败", error);
            return null;
        }
    }

    // 方法失败时没有返回值，取值失败属于正常情况；日志不输出异常消息，避免带出参数内容
    private String evaluate(String expression, EvaluationContext context, boolean success) {
        try {
            return AuditDetails.text(
                    expressions
                            .computeIfAbsent(expression, parser::parseExpression)
                            .getValue(context));
        } catch (RuntimeException error) {
            if (success)
                LOG.warn("审计日志取值失败, expression:{}, error:{}", expression, error.getClass().getName());
            return null;
        }
    }

    // 非业务异常的消息可能包含 SQL 或数据内容，只保留类名
    private static String reason(Throwable error) {
        if (error == null) return null;
        boolean business = error instanceof BizException || error instanceof AuthorizeException;
        return business && error.getMessage() != null
                ? error.getMessage()
                : error.getClass().getName();
    }
}
