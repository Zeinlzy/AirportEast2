package com.qtz.airporteast2.voice.service.model;

public record AsrStreamEvent(
        String type,
        String sessionId,
        Long turnId,
        String text,
        String error
) {

    public static AsrStreamEvent ready(String sessionId) {
        return new AsrStreamEvent("ready", sessionId, null, "", null);
    }

    public static AsrStreamEvent partial(String sessionId, String text) {
        return new AsrStreamEvent("partial", sessionId, null, text, null);
    }

    public static AsrStreamEvent fin(String sessionId, long turnId, String text) {
        return new AsrStreamEvent("final", sessionId, turnId, text, null);
    }

    public static AsrStreamEvent err(String sessionId, Long turnId, String error) {
        return new AsrStreamEvent("error", sessionId, turnId, "", error);
    }
}
