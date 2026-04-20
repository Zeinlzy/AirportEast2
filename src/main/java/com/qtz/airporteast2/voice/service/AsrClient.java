package com.qtz.airporteast2.voice.service;

import com.qtz.airporteast2.voice.service.model.AsrStreamEvent;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface AsrClient {

    // Legacy one-shot APIs (kept for REST pipeline and fallback).
    Mono<String> transcribePartial(byte[] audioPcm, String sessionId, long turnId);

    Mono<String> transcribeFinal(byte[] audioPcm, String sessionId, long turnId);

    // True streaming APIs (WebSocket or similar).
    default boolean isStreamingEnabled() {
        return false;
    }

    default Mono<Void> openStream(String sessionId) {
        return Mono.empty();
    }

    default Mono<Void> closeStream(String sessionId) {
        return Mono.empty();
    }

    default Mono<Void> resetStream(String sessionId) {
        return Mono.empty();
    }

    default Mono<Void> sendAudioChunk(String sessionId, byte[] audioPcmChunk) {
        return Mono.empty();
    }

    default Mono<String> finalizeStream(String sessionId, long turnId) {
        return Mono.just("");
    }

    default Flux<AsrStreamEvent> streamEvents(String sessionId) {
        return Flux.empty();
    }

    boolean isAvailable();
}