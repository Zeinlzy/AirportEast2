package com.qtz.airporteast2.voice.kb.util;

import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

public final class TextChunker {

    private TextChunker() {
    }

    public static List<String> chunk(String text, int chunkSize, int overlap) {
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        int size = Math.max(200, chunkSize);
        int ov = Math.max(0, Math.min(overlap, size / 2));

        String normalized = normalize(text);
        List<String> out = new ArrayList<>();

        int pos = 0;
        while (pos < normalized.length()) {
            int hardEnd = Math.min(pos + size, normalized.length());
            int end = findNiceBreak(normalized, pos, hardEnd);
            String part = normalized.substring(pos, end).trim();
            if (part.length() >= 20) {
                out.add(part);
            }
            if (end >= normalized.length()) {
                break;
            }
            int next = Math.max(0, end - ov);
            pos = next <= pos ? end : next;
        }
        return out;
    }

    private static String normalize(String text) {
        String s = text.replace('\u0000', ' ')
                .replace("\r", "\n");
        s = s.replaceAll("[ \\t\\x0B\\f]+", " ");
        s = s.replaceAll("\\n{3,}", "\n\n");
        return s.trim();
    }

    private static int findNiceBreak(String text, int start, int hardEnd) {
        if (hardEnd >= text.length()) {
            return text.length();
        }
        int searchStart = start + Math.max(0, (hardEnd - start) * 3 / 5);
        int best = -1;
        for (int i = hardEnd - 1; i >= searchStart; i--) {
            char c = text.charAt(i);
            if (c == '\n' || c == '。' || c == '！' || c == '？' || c == '.' || c == '!' || c == '?' || c == ';' || c == '；') {
                best = i + 1;
                break;
            }
        }
        if (best > 0) {
            return best;
        }
        return hardEnd;
    }
}
