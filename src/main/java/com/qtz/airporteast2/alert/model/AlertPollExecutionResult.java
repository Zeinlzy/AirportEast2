package com.qtz.airporteast2.alert.model;

public record AlertPollExecutionResult(
        int pointCount,
        int abnormalCount,
        int smsSuccessCount,
        int smsFailureCount,
        String status,
        String errorMessage
) {
}
