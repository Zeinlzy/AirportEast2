package com.qtz.airporteast2.voice.service.model;

import java.util.Map;

public record ServerEventMessage(
        String type,
        String sessionId,
        long turnId,
        String state,
        String text,
        long timestamp,
        Map<String, Object> meta
) {
}
