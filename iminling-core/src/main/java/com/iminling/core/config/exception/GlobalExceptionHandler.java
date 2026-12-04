package com.iminling.core.config.exception;

import com.iminling.common.json.JsonUtil;
import com.iminling.core.config.value.ResultModel;
import com.iminling.core.constant.MessageCode;
import com.iminling.core.exception.*;
import com.iminling.core.notice.ErrorNotifier;

import jakarta.servlet.http.*;
import jakarta.validation.ValidationException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.validation.BindException;
import org.springframework.web.bind.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final ErrorNotifier notifier;
    private final ErrorProperties properties;
    private final Function<Throwable, String> renderer;

    public GlobalExceptionHandler(
            ErrorNotifier notifier,
            ErrorProperties properties,
            Function<Throwable, String> renderer) {
        this.notifier = notifier;
        this.properties = properties;
        this.renderer = renderer;
    }

    @ExceptionHandler(BindException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ResultModel<?> validExceptionHandler(BindException error) {
        var fields = new LinkedHashMap<String, String>();
        error.getBindingResult()
                .getFieldErrors()
                .forEach(field -> fields.put(field.getField(), field.getDefaultMessage()));
        return ResultModel.fail(JsonUtil.obj2Str(fields));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ResultModel<?> methodArgumentNotValidExceptionHandler(
            MethodArgumentNotValidException error) {
        return ResultModel.fail(
                error.getBindingResult().getFieldErrors().stream()
                        .map(field -> String.valueOf(field.getDefaultMessage()))
                        .collect(Collectors.joining("、")));
    }

    @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ResultModel<?> noHandlerFoundExceptionHandler(
            Exception error, HttpServletRequest request) {
        return ResultModel.fail("url:" + request.getServletPath() + " not found", 404);
    }

    @ExceptionHandler(AuthorizeException.class)
    public ResultModel<?> authorizeExceptionHandler(
            AuthorizeException error, HttpServletRequest request, HttpServletResponse response) {
        response.setStatus(error.getErrorCode().getCode());
        return ResultModel.fail(error.getErrorCode());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ResultModel<?> missingServletRequestParameterExceptionHandler(
            MissingServletRequestParameterException error) {
        return ResultModel.fail(error.getParameterName() + "不能为空");
    }

    @ExceptionHandler(ValidationException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ResultModel<?> validationExceptionHandler(
            ValidationException error, HttpServletRequest request) {
        return ResultModel.fail(error.getMessage() == null ? "" : error.getMessage());
    }

    @ExceptionHandler(BizException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ResultModel<?> baseExceptionHandler(BizException error) {
        return error.getErrorCode() == null
                ? ResultModel.fail(error.getMessage())
                : ResultModel.fail(error.getErrorCode());
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ResultModel<?> exceptionHandler(Exception error, HttpServletRequest request) {
        LOG.error("Exception, url:{}", request.getRequestURI(), error);
        if (properties.getNotice().isWeb()) sendNotice(error, request);
        if (!debugRequested(request)) return ResultModel.fail(MessageCode.RESULT_FAIL);
        ResultModel<Object> result = ResultModel.fail(error.toString());
        result.setData(renderer.apply(error));
        return result;
    }

    // 通知失败不影响响应
    private void sendNotice(Exception error, HttpServletRequest request) {
        try {
            notifier.notify(request.getMethod() + " " + request.getRequestURI(), error);
        } catch (RuntimeException noticeError) {
            LOG.warn("Failed to send error notice, url:{}", request.getRequestURI(), noticeError);
        }
    }

    // 仅在开启且配置了非空令牌时，按常量时间比较请求头
    private boolean debugRequested(HttpServletRequest request) {
        ErrorProperties.Debug debug = properties.getDebug();
        if (!debug.isEnabled() || debug.getToken() == null || debug.getToken().isBlank())
            return false;
        String value = request.getHeader(debug.getHeader());
        return value != null
                && MessageDigest.isEqual(
                        value.getBytes(StandardCharsets.UTF_8),
                        debug.getToken().getBytes(StandardCharsets.UTF_8));
    }
}
