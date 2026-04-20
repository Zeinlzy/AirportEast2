package com.qtz.airporteast2.voice.service.model;

import java.util.List;

public record RagContext(
        boolean hit,
        List<String> references,
        String promptContext
) {

    public static RagContext empty() {
        return new RagContext(false, List.of(), "");
    }
}
