package com.qtz.airporteast2.voice.service;

import com.qtz.airporteast2.voice.kb.util.MarkdownSectionSplitter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownSectionSplitterTest {

    @Test
    void splitsMarkdownByHeadingPath() {
        String markdown = """
                # Airport Guide

                Intro text.

                ## Parking
                Parking answer.

                ### Invoice
                Invoice answer.
                """;

        List<MarkdownSectionSplitter.MarkdownSection> sections = MarkdownSectionSplitter.split(markdown, 800, 120);

        assertEquals(3, sections.size());
        assertEquals("Airport Guide", sections.get(0).titlePath());
        assertEquals("Airport Guide > Parking", sections.get(1).titlePath());
        assertEquals("Airport Guide > Parking > Invoice", sections.get(2).titlePath());
        assertTrue(sections.get(2).content().contains("Invoice answer."));
    }

    @Test
    void ignoresHeadingsInsideCodeFences() {
        String markdown = """
                # Root
                ```md
                ## Not A Section
                ```
                Root answer.
                """;

        List<MarkdownSectionSplitter.MarkdownSection> sections = MarkdownSectionSplitter.split(markdown, 800, 120);

        assertEquals(1, sections.size());
        assertEquals("Root", sections.get(0).titlePath());
        assertTrue(sections.get(0).content().contains("## Not A Section"));
    }

    @Test
    void splitsLongSectionWithSameTitle() {
        String markdown = "# Long\n\n" + "abcdefghij ".repeat(80);

        List<MarkdownSectionSplitter.MarkdownSection> sections = MarkdownSectionSplitter.split(markdown, 220, 40);

        assertTrue(sections.size() > 1);
        assertTrue(sections.stream().allMatch(section -> "Long".equals(section.titlePath())));
    }
}
