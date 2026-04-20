package com.qtz.airporteast2.voice.service;

import reactor.core.publisher.Flux;

public interface TtsClient {

    Flux<byte[]> synthesize(String text, String sessionId, long turnId);

    boolean isAvailable();
}
