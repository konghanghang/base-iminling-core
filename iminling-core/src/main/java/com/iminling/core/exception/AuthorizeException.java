package com.iminling.core.exception;

import com.iminling.core.constant.ErrorCode;
import com.iminling.core.constant.MessageCode;

/** 认证或授权失败；错误码的 code 同时作为 HTTP 状态，应使用 4xx 范围的码。 */
public class AuthorizeException extends RuntimeException {
    private final ErrorCode errorCode;

    public AuthorizeException() {
        this(MessageCode.PERMISSION_DENY);
    }

    public AuthorizeException(ErrorCode code) {
        super(code.getMessage());
        this.errorCode = code;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
