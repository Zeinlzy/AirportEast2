package com.qtz.airporteast2.sms.controller;

import com.qtz.airporteast2.data.model.Result;
import com.qtz.airporteast2.data.model.ResultCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.stream.Collectors;

@RestControllerAdvice(basePackages = "com.qtz.airporteast2.sms")
@ConditionalOnProperty(name = "sms.enabled", havingValue = "true")
public class SmsExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(SmsExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<String> details = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(this::formatFieldError)
                .collect(Collectors.toList());

        log.warn("[sms-module] validation failed. path={}, details={}", pathOf(request), details);
        return ResponseEntity.badRequest().body(
                Result.error(ResultCode.BAD_REQUEST, "短信测试请求参数不合法", details, "请检查手机号、模板编码和模板参数")
        );
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Result<Void>> handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
        List<String> details = ex.getConstraintViolations()
                .stream()
                .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
                .collect(Collectors.toList());

        log.warn("[sms-module] constraint violation. path={}, details={}", pathOf(request), details);
        return ResponseEntity.badRequest().body(
                Result.error(ResultCode.BAD_REQUEST, "短信测试请求参数不合法", details, "请检查请求参数后重试")
        );
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Result<Void>> handleBadRequest(IllegalArgumentException ex, HttpServletRequest request) {
        log.warn("[sms-module] bad request. path={}, message={}", pathOf(request), ex.getMessage());
        return ResponseEntity.badRequest().body(
                Result.error(ResultCode.BAD_REQUEST, ex.getMessage(), List.of(), "请修正请求内容后重试")
        );
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Result<Void>> handleUnavailable(IllegalStateException ex, HttpServletRequest request) {
        log.warn("[sms-module] unavailable. path={}, message={}", pathOf(request), ex.getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(
                Result.error(ResultCode.SERVICE_UNAVAILABLE, ex.getMessage(), List.of(), "请检查短信配置、模板状态和阿里云账号权限")
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleOther(Exception ex, HttpServletRequest request) {
        log.error("[sms-module] unexpected error. path={}", pathOf(request), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                Result.error(ResultCode.INTERNAL_ERROR, "短信模块处理失败", List.of(), "请稍后重试，必要时检查服务日志")
        );
    }

    private String formatFieldError(FieldError error) {
        return error.getField() + ": " + (error.getDefaultMessage() == null ? "参数不合法" : error.getDefaultMessage());
    }

    private String pathOf(HttpServletRequest request) {
        return request == null ? "" : request.getRequestURI();
    }
}
