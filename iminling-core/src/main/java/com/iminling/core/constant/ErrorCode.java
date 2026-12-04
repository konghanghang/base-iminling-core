package com.iminling.core.constant;

/** 错误码契约；业务自定义枚举实现本接口即可用于异常与统一返回。 */
public interface ErrorCode {
    int getCode();

    String getMessage();
}
