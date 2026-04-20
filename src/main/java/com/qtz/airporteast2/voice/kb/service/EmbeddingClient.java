package com.qtz.airporteast2.voice.kb.service;

import reactor.core.publisher.Mono;

public interface EmbeddingClient {

    Mono<double[]> embed(String text);

    boolean isAvailable();
}
