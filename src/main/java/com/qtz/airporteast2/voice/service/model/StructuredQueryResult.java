package com.qtz.airporteast2.voice.service.model;

import java.util.List;

public record StructuredQueryResult(
        Status status,
        String answer,
        String speechAnswer,
        String dataType,
        String queryType,
        List<String> identifiers,
        List<String> references,
        String reason,
        StructuredQueryContext nextContext
) {
    public StructuredQueryResult {
        identifiers = identifiers == null ? List.of() : List.copyOf(identifiers);
        references = references == null ? List.of() : List.copyOf(references);
    }

    public static StructuredQueryResult noMatch() {
        return new StructuredQueryResult(Status.NO_MATCH, "", "", "", "", List.of(), List.of(), "", null);
    }

    public static StructuredQueryResult fallback(String reason) {
        return new StructuredQueryResult(Status.FALLBACK, "", "", "", "", List.of(), List.of(), reason, null);
    }

    public boolean isTerminal() {
        return status == Status.HIT || status == Status.NOT_FOUND;
    }

    public boolean shouldFallbackToRag() {
        return status == Status.NO_MATCH || status == Status.FALLBACK;
    }

    public enum Status {
        HIT,
        NOT_FOUND,
        FALLBACK,
        NO_MATCH
    }
}
