package com.qtz.airporteast2.voice.service.model;

import java.util.List;

public record VoicePipelineResult(
        String userText,
        String responseText,
        List<String> references,
        byte[] audioPcm,
        long durationMs
) {
}
