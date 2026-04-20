package com.qtz.airporteast2.voice.service.model;

import java.util.List;

public record VoiceTextStreamChunk(
        String type,
        String text,
        List<String> references,
        Long duration,
        String errorMessage
) {

    public static VoiceTextStreamChunk token(String text) {
        return new VoiceTextStreamChunk("token", text, List.of(), null, null);
    }

    public static VoiceTextStreamChunk done(List<String> references, long duration) {
        return new VoiceTextStreamChunk("done", "", references == null ? List.of() : references, duration, null);
    }

    public static VoiceTextStreamChunk error(String errorMessage) {
        return new VoiceTextStreamChunk("error", "", List.of(), null, errorMessage);
    }
}
