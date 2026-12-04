package com.iminling.web.audit;

import org.springframework.aop.Advisor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Role;
import org.springframework.core.Ordered;

/** 审计日志，只作用于标注了 {@link Audit} 的方法。 */
@AutoConfiguration
public class AuditAutoConfiguration {
    /** 位于分布式锁、事务和参数校验切面外层，事务结束后才记录。 */
    public static final int ADVISOR_ORDER = Ordered.LOWEST_PRECEDENCE - 2000;

    @Bean
    @ConditionalOnMissingBean(AuditRecorder.class)
    public LogAuditRecorder logAuditRecorder() {
        return new LogAuditRecorder();
    }

    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    public static Advisor auditAdvisor(
            ObjectProvider<AuditRecorder> recorders,
            ObjectProvider<AuditOperatorProvider> operators) {
        var advisor =
                new DefaultPointcutAdvisor(
                        new AnnotationMatchingPointcut(null, Audit.class, true),
                        new AuditInterceptor(recorders, operators));
        advisor.setOrder(ADVISOR_ORDER);
        return advisor;
    }
}
