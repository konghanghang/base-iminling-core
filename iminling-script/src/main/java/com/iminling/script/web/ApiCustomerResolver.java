package com.iminling.script.web;

/** 将 appKey 转换为客户标识，由业务实现。 */
@FunctionalInterface
public interface ApiCustomerResolver {
    /** 账号不存在或已停用时返回 null，请求按原流程处理。 */
    String resolve(String appKey);
}
