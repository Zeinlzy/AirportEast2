package com.qtz.airporteast2.alert.model;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;

public record AlertTelemetrySnapshot(
        String mpsId,
        BigDecimal value,
        BigDecimal diffValue,
        BigDecimal accValue,
        BigDecimal speed,
        JsonNode rawPayload
) {
}
