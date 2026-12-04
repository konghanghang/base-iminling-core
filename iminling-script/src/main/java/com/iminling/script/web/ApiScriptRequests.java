package com.iminling.script.web;

import jakarta.servlet.ServletRequest;

/** 供后续业务过滤器读取脚本处理结果。 */
public final class ApiScriptRequests {
    private static final String VERIFIED = ApiScriptRequests.class.getName() + ".verified";
    private static final String CUSTOMER = ApiScriptRequests.class.getName() + ".customer";

    private ApiScriptRequests() {}

    /** 脚本已验签时返回 true，业务默认验签应跳过。 */
    public static boolean isVerified(ServletRequest request) {
        return Boolean.TRUE.equals(request.getAttribute(VERIFIED));
    }

    /** 经过脚本处理的请求返回客户标识，否则返回 null。 */
    public static String customer(ServletRequest request) {
        return (String) request.getAttribute(CUSTOMER);
    }

    static void mark(ServletRequest request, String customer, boolean verified) {
        request.setAttribute(CUSTOMER, customer);
        request.setAttribute(VERIFIED, verified);
    }
}
