package com.qtz.airporteast2.voice.service;

import com.qtz.airporteast2.voice.service.model.RagContext;
import reactor.core.publisher.Mono;

public interface RagService {

    Mono<RagContext> retrieve(String query);

    default Mono<RagContext> retrieveFast(String query) {
        return retrieve(query);
    }

    boolean isAvailable();
}
