package com.qtz.airporteast2.data.exception;

import java.time.Instant;
import java.util.List;

public record DataErrorResponse(
        int code,
        String error,
        String errorCode,
        String message,
        List<String> details,
        String suggestion,
        String path,
        String requestId,
        Instant timestamp
) {
}