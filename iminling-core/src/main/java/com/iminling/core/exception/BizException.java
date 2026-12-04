package com.iminling.core.exception;

import com.iminling.core.constant.ErrorCode;
import com.iminling.core.constant.MessageCode;

public class BizException extends RuntimeException {
    private ErrorCode errorCode;

    public BizException() {
        this(MessageCode.RESULT_FAIL);
    }

    public BizException(String message) {
        super(message);
    }

    public BizException(ErrorCode code) {
        super(code.getMessage());
        this.errorCode = code;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(ErrorCode code) {
        this.errorCode = code;
    }
}
