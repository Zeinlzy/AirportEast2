package com.qtz.airporteast2.voice.service.impl;

import com.qtz.airporteast2.voice.config.VoiceProperties;
import com.qtz.airporteast2.voice.service.model.RagContext;
import com.qtz.airporteast2.voice.service.RagService;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
@ConditionalOnProperty(name = "voice.rag.mode", havingValue = "simple", matchIfMissing = true)
public class SimpleRagService implements RagService {

    private static final Logger log = LoggerFactory.getLogger(SimpleRagService.class);

    private final VoiceProperties voiceProperties;
    private final List<String> knowledgeSnippets = new ArrayList<>();
    private final boolean simpleDisabled = true;

    public SimpleRagService(VoiceProperties voiceProperties) {
        this.voiceProperties = voiceProperties;
    }

    @PostConstruct
    public void init() {
        if (simpleDisabled) {
            log.warn("Simple RAG is disabled (simpleDisabled=true).");
            return;
        }
        if (!voiceProperties.getRag().isEnabled()) {
            return;
        }
        if (voiceProperties.getRag().getSnippets() != null) {
            voiceProperties.getRag().getSnippets().stream()
                    .filter(StringUtils::hasText)
                    .map(String::trim)
                    .forEach(knowledgeSnippets::add);
        }
        String file = voiceProperties.getRag().getKnowledgeFile();
        if (StringUtils.hasText(file)) {
            try {
                Path path = Path.of(file);
                if (Files.exists(path)) {
                    List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
                    lines.stream().filter(line -> StringUtils.hasText(line) && line.trim().length() > 8)
                            .map(String::trim)
                            .forEach(knowledgeSnippets::add);
                }
            } catch (Exception ex) {
                log.warn("Failed to load knowledge file: {}", ex.getMessage());
            }
        }
    }

    @Override
    public Mono<RagContext> retrieve(String query) {
        if (simpleDisabled) {
            return Mono.just(RagContext.empty());
        }
        return Mono.fromSupplier(() -> {
            if (!voiceProperties.getRag().isEnabled() || !StringUtils.hasText(query) || knowledgeSnippets.isEmpty()) {
                return RagContext.empty();
            }
            List<ScoredSnippet> scored = knowledgeSnippets.stream()
                    .map(snippet -> new ScoredSnippet(snippet, score(query, snippet)))
                    .filter(it -> it.score >= voiceProperties.getRag().getMinScore())
                    .sorted(Comparator.comparingInt(ScoredSnippet::score).reversed())
                    .limit(voiceProperties.getRag().getTopK())
                    .toList();

            if (scored.isEmpty()) {
                return RagContext.empty();
            }

            List<String> refs = scored.stream().map(ScoredSnippet::text).toList();
            StringBuilder promptContext = new StringBuilder();
            for (int i = 0; i < refs.size(); i++) {
                promptContext.append(i + 1).append('.').append(' ').append(refs.get(i)).append('\n');
            }
            return new RagContext(true, refs, promptContext.toString());
        });
    }

    @Override
    public boolean isAvailable() {
        return voiceProperties.getRag().isEnabled() && !simpleDisabled;
    }

    private int score(String query, String snippet) {
        String q = query.toLowerCase(Locale.ROOT);
        String s = snippet.toLowerCase(Locale.ROOT);
        int score = 0;
        if (s.contains(q)) {
            score += 5;
        }
        String[] tokens = q.split("[\\s,，。！？!?；;:：\\n\\t]+");
        for (String token : tokens) {
            if (token.length() < 2) {
                continue;
            }
            if (s.contains(token)) {
                score += 1;
            }
        }
        return score;
    }

    private record ScoredSnippet(String text, int score) {
    }
}
