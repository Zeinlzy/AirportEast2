package com.qtz.airporteast2.alert.controller;

import com.qtz.airporteast2.alert.exception.AlertModuleException;
import com.qtz.airporteast2.data.model.Result;
import com.qtz.airporteast2.data.model.ResultCode;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

@RestControllerAdvice(basePackages = "com.qtz.airporteast2.alert")
@ConditionalOnProperty(name = "alert.module.enabled", havingValue = "true")
public class AlertExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(AlertExceptionHandler.class);

    @ExceptionHandler(AlertModuleException.class)
    public ResponseEntity<Result<Void>> handleAlertModuleException(AlertModuleException ex, HttpServletRequest request) {
        log.warn("[alert-module] path={} code={} message={}", pathOf(request), ex.getErrorCode(), ex.getMessage());
        return ResponseEntity.status(ex.getStatus()).body(
                Result.error(resolveResultCode(ex), ex.getMessage(), ex.getDetails(), ex.getSuggestion())
        );
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Result<Void>> handleBadRequest(IllegalArgumentException ex, HttpServletRequest request) {
        log.warn("[alert-module] bad request. path={} message={}", pathOf(request), ex.getMessage());
        return ResponseEntity.badRequest().body(
                Result.error(ResultCode.BAD_REQUEST, ex.getMessage(), List.of(), "请修正请求内容后重试")
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("[alert-module] unexpected error. path={}", pathOf(request), ex);
        return ResponseEntity.internalServerError().body(
                Result.error(ResultCode.INTERNAL_ERROR, "Alert 模块处理失败", List.of(), "请稍后重试，必要时检查服务日志")
        );
    }

    private ResultCode resolveResultCode(AlertModuleException ex) {
        int status = ex.getStatus().value();
        if (status == 400) {
            return ResultCode.BAD_REQUEST;
        }
        if (status == 404) {
            return ResultCode.NOT_FOUND;
        }
        if (status == 503) {
            return ResultCode.SERVICE_UNAVAILABLE;
        }
        return ResultCode.INTERNAL_ERROR;
    }

    private String pathOf(HttpServletRequest request) {
        return request == null ? "" : request.getRequestURI();
    }
}
