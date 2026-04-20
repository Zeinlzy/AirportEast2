package com.qtz.airporteast2.voice.service.model;

import java.util.List;

public record StructuredQueryContext(
        String dataType,
        List<String> identifiers,
        String fieldIntent,
        long updatedAtMs
) {
    public StructuredQueryContext {
        identifiers = identifiers == null ? List.of() : List.copyOf(identifiers);
    }
}
