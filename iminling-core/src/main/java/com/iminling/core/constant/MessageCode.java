package com.iminling.core.constant;

/** 通用错误码，业务错误码由业务自行实现 {@link ErrorCode}。 */
public enum MessageCode implements ErrorCode {
    RESULT_OK(200, "请求成功"),
    RESULT_FAIL(500, "系统异常"),

    BAD_REQUEST(400, "Bad Request!"),
    UNAUTHORIZED(401, "未登录"),
    FORBIDDEN(403, "Forbidden"),
    NOT_FOUND(404, "Not Found"),
    METHOD_NOT_ALLOWED(405, "Method Not Allowed"),
    NOT_ACCEPTABLE(406, "Not Acceptable"),

    TOKEN_NULL(401, "token为空"),
    TOKEN_EXPIRED(401, "token过期"),
    TOKEN_ERROR(401, "token校验失败"),
    TOKEN_SIGNATURE_ERROR(401, "签名校验失败"),
    PERMISSION_DENY(403, "无权操作"),

    PARAM_ERROR(800, "参数异常");

    private final int code;
    private final String message;

    MessageCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public int getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }
}
