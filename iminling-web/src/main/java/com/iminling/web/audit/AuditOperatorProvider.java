package com.iminling.web.audit;

/** 由业务实现，返回当前操作人；未登录时返回 null。 */
@FunctionalInterface
public interface AuditOperatorProvider {
    AuditOperator current();
}
