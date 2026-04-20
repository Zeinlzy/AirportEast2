package com.qtz.airporteast2.alert.exception;

import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Objects;

public class AlertModuleException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;
    private final List<String> details;
    private final String suggestion;

    public AlertModuleException(HttpStatus status, String errorCode, String message, List<String> details, String suggestion) {
        this(status, errorCode, message, details, suggestion, null);
    }

    public AlertModuleException(HttpStatus status, String errorCode, String message, List<String> details, String suggestion, Throwable cause) {
        super(message, cause);
        this.status = Objects.requireNonNull(status, "status");
        this.errorCode = errorCode == null || errorCode.isBlank() ? status.name() : errorCode;
        this.details = details == null ? List.of() : List.copyOf(details);
        this.suggestion = suggestion;
    }

    public static AlertModuleException badRequest(String errorCode, String message, List<String> details, String suggestion) {
        return new AlertModuleException(HttpStatus.BAD_REQUEST, errorCode, message, details, suggestion);
    }

    public static AlertModuleException notFound(String errorCode, String message, List<String> details, String suggestion) {
        return new AlertModuleException(HttpStatus.NOT_FOUND, errorCode, message, details, suggestion);
    }

    public static AlertModuleException unavailable(String errorCode, String message, List<String> details, String suggestion) {
        return new AlertModuleException(HttpStatus.SERVICE_UNAVAILABLE, errorCode, message, details, suggestion);
    }

    public static AlertModuleException unavailable(String errorCode, String message, List<String> details, String suggestion, Throwable cause) {
        return new AlertModuleException(HttpStatus.SERVICE_UNAVAILABLE, errorCode, message, details, suggestion, cause);
    }

    public static AlertModuleException internal(String errorCode, String message, List<String> details, String suggestion, Throwable cause) {
        return new AlertModuleException(HttpStatus.INTERNAL_SERVER_ERROR, errorCode, message, details, suggestion, cause);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public List<String> getDetails() {
        return details;
    }

    public String getSuggestion() {
        return suggestion;
    }
}
