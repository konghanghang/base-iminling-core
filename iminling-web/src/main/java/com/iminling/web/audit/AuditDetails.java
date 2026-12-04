package com.iminling.web.audit;

import com.iminling.common.json.JsonUtil;

import org.springframework.beans.BeanUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/** 在 {@link Audit} 方法执行过程中补充字段，例如修改前后的值。 */
public final class AuditDetails {
    private static final ThreadLocal<Map<String, String>> CURRENT = new ThreadLocal<>();

    private AuditDetails() {}

    /** 写入当前审计日志；不在审计方法内时忽略。 */
    public static void put(String name, Object value) {
        Map<String, String> details = CURRENT.get();
        if (details != null) details.put(name, text(value));
    }

    // 返回外层审计方法的字段，结束时用于恢复
    static Map<String, String> begin() {
        Map<String, String> outer = CURRENT.get();
        CURRENT.set(new LinkedHashMap<>());
        return outer;
    }

    static Map<String, String> end(Map<String, String> outer) {
        Map<String, String> details = CURRENT.get();
        if (outer == null) CURRENT.remove();
        else CURRENT.set(outer);
        return details;
    }

    // 立即转成文本，避免对象随后被修改
    static String text(Object value) {
        if (value == null) return null;
        return BeanUtils.isSimpleValueType(value.getClass())
                ? value.toString()
                : JsonUtil.obj2Str(value);
    }
}
