package com.qtz.airporteast2.voice.util;

import reactor.core.Disposable;
import reactor.core.publisher.Flux;

import java.util.Set;

public class SentenceChunker {

    private static final Set<Character> ENDINGS = Set.of('\u3002', '\uFF01', '\uFF1F', '.', '!', '?', ';', '\uFF1B', '\n');

    public Flux<String> chunk(Flux<String> tokens) {
        return Flux.create(sink -> {
            StringBuilder buffer = new StringBuilder();
            Disposable upstream = tokens.subscribe(
                    token -> {
                        if (token == null || token.isBlank()) {
                            return;
                        }
                        buffer.append(token);
                        if (shouldFlush(buffer)) {
                            sink.next(buffer.toString());
                            buffer.setLength(0);
                        }
                    },
                    sink::error,
                    () -> {
                        if (buffer.length() > 0) {
                            sink.next(buffer.toString());
                        }
                        sink.complete();
                    }
            );
            sink.onCancel(upstream::dispose);
            sink.onDispose(upstream::dispose);
        });
    }

    private boolean shouldFlush(StringBuilder buffer) {
        if (buffer.length() == 0) {
            return false;
        }
        char last = buffer.charAt(buffer.length() - 1);
        if (ENDINGS.contains(last)) {
            return true;
        }
        return buffer.length() >= 40 && (last == '\uFF0C' || last == ',') || buffer.length() >= 80;
    }
}
