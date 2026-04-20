package com.qtz.airporteast2.voice.kb.util;

import org.apache.tika.Tika;

import java.nio.file.Path;

public final class TikaTextExtractor {

    private static final Tika tika = new Tika();

    private TikaTextExtractor() {
    }

    public static String extractText(Path file) {
        try {
            return tika.parseToString(file);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to parse file: " + file, e);
        }
    }
}
