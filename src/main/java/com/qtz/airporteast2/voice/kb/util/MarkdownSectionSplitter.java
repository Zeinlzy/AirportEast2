package com.qtz.airporteast2.voice.kb.util;

import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MarkdownSectionSplitter {

    private static final Pattern HEADING_PATTERN = Pattern.compile("^(#{1,3})\\s+(.+?)\\s*#*\\s*$");
    private static final Pattern FENCE_PATTERN = Pattern.compile("^\\s*(```|~~~)");

    private MarkdownSectionSplitter() {
    }

    public static List<MarkdownSection> split(String markdown, int maxSectionSize, int overlap) {
        if (!StringUtils.hasText(markdown)) {
            return List.of();
        }

        List<MarkdownSection> sections = new ArrayList<>();
        String[] titleStack = new String[3];
        String currentTitle = "";
        StringBuilder currentBody = new StringBuilder();
        boolean inFence = false;

        String normalized = markdown.replace("\r", "");
        String[] lines = normalized.split("\n", -1);
        for (String line : lines) {
            if (FENCE_PATTERN.matcher(line).find()) {
                inFence = !inFence;
            }

            Matcher heading = inFence ? null : HEADING_PATTERN.matcher(line);
            if (heading != null && heading.matches()) {
                addSection(sections, currentTitle, currentBody.toString(), maxSectionSize, overlap);

                int level = heading.group(1).length();
                titleStack[level - 1] = cleanHeading(heading.group(2));
                for (int i = level; i < titleStack.length; i++) {
                    titleStack[i] = "";
                }
                currentTitle = titlePath(titleStack);
                currentBody.setLength(0);
                continue;
            }

            currentBody.append(line).append('\n');
        }

        addSection(sections, currentTitle, currentBody.toString(), maxSectionSize, overlap);
        return sections;
    }

    private static void addSection(List<MarkdownSection> sections,
                                   String title,
                                   String body,
                                   int maxSectionSize,
                                   int overlap) {
        String cleanedTitle = safe(title);
        String cleanedBody = body == null ? "" : body.trim();
        if (!StringUtils.hasText(cleanedTitle) && !StringUtils.hasText(cleanedBody)) {
            return;
        }

        String content = StringUtils.hasText(cleanedTitle)
                ? cleanedTitle + "\n\n" + cleanedBody
                : cleanedBody;
        content = content.trim();
        if (!StringUtils.hasText(content)) {
            return;
        }

        int max = Math.max(200, maxSectionSize);
        if (content.length() <= max) {
            sections.add(new MarkdownSection(cleanedTitle, content));
            return;
        }

        List<String> chunks = TextChunker.chunk(content, max, overlap);
        if (chunks.isEmpty()) {
            sections.add(new MarkdownSection(cleanedTitle, content));
            return;
        }
        for (String chunk : chunks) {
            sections.add(new MarkdownSection(cleanedTitle, chunk));
        }
    }

    private static String cleanHeading(String raw) {
        String s = raw == null ? "" : raw.trim();
        s = s.replaceAll("\\s+", " ");
        return s;
    }

    private static String titlePath(String[] titles) {
        List<String> parts = new ArrayList<>();
        for (String title : titles) {
            if (StringUtils.hasText(title)) {
                parts.add(title.trim());
            }
        }
        return String.join(" > ", parts);
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    public record MarkdownSection(String titlePath, String content) {
    }
}
