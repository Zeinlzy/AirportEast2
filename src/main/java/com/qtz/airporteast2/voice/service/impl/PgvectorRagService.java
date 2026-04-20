package com.qtz.airporteast2.voice.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.voice.config.VoiceProperties;
import com.qtz.airporteast2.voice.kb.service.EmbeddingClient;
import com.qtz.airporteast2.voice.kb.util.VectorFormatUtil;
import com.qtz.airporteast2.voice.service.model.RagContext;
import com.qtz.airporteast2.voice.service.RagService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@ConditionalOnProperty(name = "voice.rag.mode", havingValue = "vector")
public class PgvectorRagService implements RagService {

    private static final Logger log = LoggerFactory.getLogger(PgvectorRagService.class);
    private static final double RRF_K = 60.0d;
    private static final int HYBRID_FETCH_MULTIPLIER = 4;
    private static final int TITLE_SCAN_MAX = 1000;
    private static final double HIGH_TITLE_MATCH_SCORE = 0.82d;
    private static final double MIN_TITLE_CANDIDATE_SCORE = 0.45d;
    private static final Pattern TERM_PATTERN = Pattern.compile("[\\p{IsHan}A-Za-z0-9]{2,}");
    private static final Pattern INDEX_PATTERN = Pattern.compile("\\d+");
    private static final String SEARCH_SQL = """
            SELECT c.content,
                   d.file_name,
                   d.source_path,
                   c.chunk_index,
                   c.page_number,
                   c.section_title,
                   (c.embedding <=> ?) AS distance
            FROM kb_chunk c
            JOIN kb_document d ON c.document_id = d.id
            ORDER BY c.embedding <=> ?
            LIMIT ?
            """;
    private static final String KEYWORD_BASE_SQL = """
            SELECT c.content,
                   d.file_name,
                   d.source_path,
                   c.chunk_index,
                   c.page_number,
                   c.section_title
            FROM kb_chunk c
            JOIN kb_document d ON c.document_id = d.id
            WHERE
            """;
    private static final String TITLE_SCAN_SQL = """
            SELECT c.content,
                   d.file_name,
                   d.source_path,
                   c.chunk_index,
                   c.page_number,
                   c.section_title
            FROM kb_chunk c
            JOIN kb_document d ON c.document_id = d.id
            WHERE c.section_title IS NOT NULL AND c.section_title <> ''
            LIMIT ?
            """;

    private final VoiceProperties voiceProperties;
    private final JdbcTemplate jdbcTemplate;
    private final EmbeddingClient embeddingClient;
    private final WebClient webClient;
    private final ObjectMapper objectMapper;

    public PgvectorRagService(VoiceProperties voiceProperties,
                              JdbcTemplate kbJdbcTemplate,
                              EmbeddingClient embeddingClient,
                              WebClient.Builder voiceWebClientBuilder,
                              ObjectMapper objectMapper) {
        this.voiceProperties = voiceProperties;
        this.jdbcTemplate = kbJdbcTemplate;
        this.embeddingClient = embeddingClient;
        this.webClient = voiceWebClientBuilder.build();
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<RagContext> retrieve(String query) {
        return Mono.fromCallable(() -> retrieveBlocking(query, false))
                .subscribeOn(Schedulers.boundedElastic())
                .onErrorResume(ex -> {
                    log.warn("Vector RAG retrieve failed: {}", ex.getMessage());
                    return Mono.just(RagContext.empty());
                });
    }

    @Override
    public Mono<RagContext> retrieveFast(String query) {
        return Mono.fromCallable(() -> retrieveBlocking(query, true))
                .subscribeOn(Schedulers.boundedElastic())
                .onErrorResume(ex -> {
                    log.warn("Vector RAG retrieve failed: {}", ex.getMessage());
                    return Mono.just(RagContext.empty());
                });
    }

    @Override
    public boolean isAvailable() {
        return voiceProperties.getRag().isEnabled()
                && embeddingClient.isAvailable();
    }

    private RagContext retrieveBlocking(String query, boolean fastMode) {
        if (!isAvailable() || !StringUtils.hasText(query)) {
            return RagContext.empty();
        }

        int topK = Math.max(1, voiceProperties.getRag().getTopK());
        double minSimilarity = voiceProperties.getRag().getMinSimilarity();
        double maxDistance = 1.0d - Math.max(0.0d, Math.min(0.99d, minSimilarity));
        int candidateLimit = resolveCandidateLimit(topK);
        List<String> variants = buildQueryVariants(query);
        List<String> terms = extractSearchTerms(query, variants);

        List<KbHit> titleHits = retrieveTitleCandidates(query, terms, candidateLimit);
        boolean directTitleHit = !titleHits.isEmpty()
                && titleHits.get(0).distance <= (1.0d - HIGH_TITLE_MATCH_SCORE);
        List<KbHit> hits;
        if (directTitleHit) {
            hits = titleHits.stream().limit(1).toList();
        } else {
            List<KbHit> vectorHits = retrieveVectorCandidates(variants, candidateLimit, maxDistance);
            List<KbHit> keywordHits = retrieveKeywordCandidates(terms, candidateLimit);
            hits = fuseAndRerank(titleHits, vectorHits, keywordHits, terms, candidateLimit);
        }
        if (!directTitleHit && !fastMode) {
            hits = rerankWithLlm(query, hits, topK);
        }
        if (hits.isEmpty()) {
            return RagContext.empty();
        }

        List<KbHit> selected = directTitleHit ? hits : selectHits(hits, topK);
        if (selected.isEmpty()) {
            return RagContext.empty();
        }

        List<String> refs = new ArrayList<>(selected.size());
        StringBuilder prompt = new StringBuilder();
        for (int i = 0; i < selected.size(); i++) {
            KbHit hit = selected.get(i);
            String ref = formatReference(hit);
            refs.add(ref);
            prompt.append(i + 1).append('.').append(' ').append(ref).append('\n');
        }

        return new RagContext(true, refs, prompt.toString());
    }

    private List<KbHit> retrieveTitleCandidates(String query, List<String> terms, int candidateLimit) {
        if (!StringUtils.hasText(query)) {
            return List.of();
        }
        int scanLimit = Math.max(200, Math.min(TITLE_SCAN_MAX, Math.max(candidateLimit, candidateLimit * 20)));
        List<KbHit> raw = jdbcTemplate.query(TITLE_SCAN_SQL, keywordHitMapper(), scanLimit);
        Map<String, KbHit> dedup = new LinkedHashMap<>();
        for (KbHit hit : raw) {
            double score = titleCandidateScore(query, hit, terms);
            if (score < MIN_TITLE_CANDIDATE_SCORE) {
                continue;
            }
            KbHit scored = withDistance(hit, 1.0d - Math.min(1.0d, Math.max(0.0d, score)));
            String key = buildHitKey(scored);
            KbHit prev = dedup.get(key);
            if (prev == null || scored.distance < prev.distance) {
                dedup.put(key, scored);
            }
        }
        return dedup.values().stream()
                .sorted(Comparator.comparingDouble(h -> h.distance))
                .limit(candidateLimit)
                .toList();
    }

    private List<KbHit> retrieveVectorCandidates(List<String> variants, int candidateLimit, double maxDistance) {
        if (variants.isEmpty()) {
            return List.of();
        }

        // Parallelize embedding generation across all variants
        List<double[]> vectors = Flux.fromIterable(variants)
                .flatMap(variant -> embeddingClient.embed(variant)
                        .onErrorResume(ex -> {
                            log.debug("RAG query embedding failed for variant: {}", ex.getMessage());
                            return Mono.just(new double[0]);
                        }))
                .collectList()
                .block();

        if (vectors == null || vectors.isEmpty()) {
            return List.of();
        }

        Map<String, KbHit> merged = new LinkedHashMap<>();
        for (double[] queryVec : vectors) {
            if (queryVec == null || queryVec.length == 0) {
                continue;
            }

            var vec = VectorFormatUtil.toPgVector(queryVec);
            List<KbHit> partial = jdbcTemplate.query(SEARCH_SQL, hitMapper(), vec, vec, candidateLimit);
            for (KbHit hit : partial) {
                if (hit.distance > maxDistance) {
                    continue;
                }
                String key = buildHitKey(hit);
                KbHit prev = merged.get(key);
                if (prev == null || hit.distance < prev.distance) {
                    merged.put(key, hit);
                }
            }
        }

        return merged.values().stream()
                .sorted(Comparator.comparingDouble(h -> h.distance))
                .limit(candidateLimit)
                .toList();
    }

    private List<KbHit> retrieveKeywordCandidates(List<String> terms, int candidateLimit) {
        if (terms == null || terms.isEmpty()) {
            return List.of();
        }

        StringBuilder sql = new StringBuilder(KEYWORD_BASE_SQL);
        List<Object> params = new ArrayList<>();
        for (int i = 0; i < terms.size(); i++) {
            if (i > 0) {
                sql.append(" OR ");
            }
            sql.append("(LOWER(c.content) LIKE ? OR LOWER(d.file_name) LIKE ? OR LOWER(COALESCE(c.section_title, '')) LIKE ?)");
            String like = "%" + terms.get(i).toLowerCase(Locale.ROOT) + "%";
            params.add(like);
            params.add(like);
            params.add(like);
        }
        int fetchLimit = Math.max(candidateLimit, candidateLimit * HYBRID_FETCH_MULTIPLIER);
        sql.append(" LIMIT ?");
        params.add(fetchLimit);

        List<KbHit> raw = jdbcTemplate.query(sql.toString(), keywordHitMapper(), params.toArray());
        Map<String, KbHit> dedup = new LinkedHashMap<>();
        for (KbHit hit : raw) {
            String key = buildHitKey(hit);
            dedup.putIfAbsent(key, hit);
        }

        return dedup.values().stream()
                .sorted(Comparator.comparingDouble((KbHit h) -> lexicalScore(h, terms)).reversed())
                .limit(candidateLimit)
                .toList();
    }

    private List<KbHit> fuseAndRerank(List<KbHit> titleHits,
                                      List<KbHit> vectorHits,
                                      List<KbHit> keywordHits,
                                      List<String> terms,
                                      int candidateLimit) {
        if ((titleHits == null || titleHits.isEmpty())
                && (vectorHits == null || vectorHits.isEmpty())
                && (keywordHits == null || keywordHits.isEmpty())) {
            return List.of();
        }
        Map<String, HybridScore> scoreMap = new LinkedHashMap<>();
        Map<String, KbHit> hitMap = new LinkedHashMap<>();

        if (titleHits != null) {
            for (int i = 0; i < titleHits.size(); i++) {
                KbHit hit = titleHits.get(i);
                String key = buildHitKey(hit);
                hitMap.putIfAbsent(key, hit);
                HybridScore s = scoreMap.computeIfAbsent(key, ignored -> new HybridScore());
                s.titleRrf += 1.0d / (RRF_K + i + 1.0d);
                s.title = Math.max(s.title, Math.max(0.0d, 1.0d - hit.distance));
            }
        }

        if (vectorHits != null) {
            for (int i = 0; i < vectorHits.size(); i++) {
                KbHit hit = vectorHits.get(i);
                String key = buildHitKey(hit);
                hitMap.putIfAbsent(key, hit);
                HybridScore s = scoreMap.computeIfAbsent(key, ignored -> new HybridScore());
                s.vectorRrf += 1.0d / (RRF_K + i + 1.0d);
                s.semantic = Math.max(s.semantic, Math.max(0.0d, 1.0d - hit.distance));
            }
        }

        if (keywordHits != null) {
            for (int i = 0; i < keywordHits.size(); i++) {
                KbHit hit = keywordHits.get(i);
                String key = buildHitKey(hit);
                hitMap.putIfAbsent(key, hit);
                HybridScore s = scoreMap.computeIfAbsent(key, ignored -> new HybridScore());
                s.keywordRrf += 1.0d / (RRF_K + i + 1.0d);
                s.lexical = Math.max(s.lexical, lexicalScore(hit, terms));
            }
        }

        List<Map.Entry<String, HybridScore>> ranked = scoreMap.entrySet().stream()
                .sorted((a, b) -> Double.compare(totalScore(b.getValue()), totalScore(a.getValue())))
                .limit(candidateLimit)
                .toList();

        List<KbHit> out = new ArrayList<>(ranked.size());
        for (int i = 0; i < ranked.size(); i++) {
            String key = ranked.get(i).getKey();
            KbHit hit = hitMap.get(key);
            if (hit == null) {
                continue;
            }
            out.add(withDistance(hit, i + 1.0d));
        }
        return out;
    }

    private List<KbHit> rerankWithLlm(String query, List<KbHit> hits, int topK) {
        if (!voiceProperties.getRag().isLlmRerankEnabled()
                || !StringUtils.hasText(query)
                || hits == null
                || hits.size() < 2
                || !StringUtils.hasText(voiceProperties.getOllama().getBaseUrl())
                || !StringUtils.hasText(voiceProperties.getOllama().getModel())) {
            return hits == null ? List.of() : hits;
        }

        int window = Math.max(topK, voiceProperties.getRag().getLlmRerankWindow());
        int limit = Math.min(window, hits.size());
        List<KbHit> windowHits = hits.subList(0, limit);
        String prompt = buildRerankPrompt(query, windowHits, topK);
        if (!StringUtils.hasText(prompt)) {
            return hits;
        }

        String response;
        try {
            response = requestRerankResponse(prompt);
        } catch (Exception ex) {
            log.debug("RAG LLM rerank failed, fallback to fused ranking: {}", ex.getMessage());
            return hits;
        }

        List<Integer> order = parseRerankOrder(response, limit);
        if (order.isEmpty()) {
            return hits;
        }

        List<KbHit> reranked = new ArrayList<>(hits.size());
        Set<Integer> used = new LinkedHashSet<>();
        for (Integer idx : order) {
            if (idx == null || idx < 1 || idx > limit) {
                continue;
            }
            int zero = idx - 1;
            if (used.add(zero)) {
                reranked.add(windowHits.get(zero));
            }
        }
        for (int i = 0; i < limit; i++) {
            if (!used.contains(i)) {
                reranked.add(windowHits.get(i));
            }
        }
        for (int i = limit; i < hits.size(); i++) {
            reranked.add(hits.get(i));
        }

        List<KbHit> out = new ArrayList<>(reranked.size());
        for (int i = 0; i < reranked.size(); i++) {
            out.add(withDistance(reranked.get(i), i + 1.0d));
        }
        return out;
    }

    private String buildRerankPrompt(String query, List<KbHit> candidates, int topK) {
        if (!StringUtils.hasText(query) || candidates == null || candidates.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(2048);
        sb.append("You are a retrieval reranker. Sort candidate snippets by relevance to the user query.\n");
        sb.append("Return only candidate numbers, separated by commas, for example: 3,1,5.\n");
        sb.append("Return at most ").append(Math.max(1, topK)).append(" numbers. Do not explain.\n\n");
        sb.append("User query: ").append(query.trim()).append("\n\n");
        sb.append("Candidates:\n");
        for (int i = 0; i < candidates.size(); i++) {
            KbHit hit = candidates.get(i);
            sb.append(i + 1).append(") ")
                    .append("file=").append(safe(hit.fileName)).append("; ")
                    .append("section=").append(safe(hit.sectionTitle)).append("; ")
                    .append("content=").append(trimForPrompt(hit.content, 180))
                    .append('\n');
        }
        sb.append("\nNumbers:");
        return sb.toString();
    }

    private String requestRerankResponse(String prompt) {
        String generateUrl = buildGenerateUrl();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", voiceProperties.getOllama().getModel());
        body.put("prompt", prompt);
        body.put("stream", false);
        body.put("options", Map.of("temperature", 0.0d));

        String resp = webClient.post()
                .uri(generateUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(String.class)
                .timeout(Duration.ofMillis(resolveRerankTimeoutMs()))
                .block();
        if (!StringUtils.hasText(resp)) {
            return "";
        }
        try {
            JsonNode json = objectMapper.readTree(resp);
            return json.path("response").asText("");
        } catch (Exception e) {
            return "";
        }
    }

    private List<Integer> parseRerankOrder(String text, int maxIndex) {
        if (!StringUtils.hasText(text) || maxIndex <= 0) {
            return List.of();
        }
        List<Integer> out = new ArrayList<>();
        Set<Integer> seen = new LinkedHashSet<>();
        Matcher m = INDEX_PATTERN.matcher(text);
        while (m.find()) {
            String raw = m.group();
            int idx;
            try {
                idx = Integer.parseInt(raw);
            } catch (Exception ignored) {
                continue;
            }
            if (idx >= 1 && idx <= maxIndex && seen.add(idx)) {
                out.add(idx);
            }
        }
        return out;
    }

    private String buildGenerateUrl() {
        String base = trimTrailingSlash(voiceProperties.getOllama().getBaseUrl());
        String path = ensureLeadingSlash(voiceProperties.getOllama().getGeneratePath());
        if (base.endsWith("/api") && path.startsWith("/api/")) {
            path = path.substring(4);
        }
        return base + path;
    }

    private String trimTrailingSlash(String value) {
        if (value == null) {
            return "";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private String ensureLeadingSlash(String value) {
        if (!StringUtils.hasText(value)) {
            return "/api/generate";
        }
        return value.startsWith("/") ? value : "/" + value;
    }

    private String trimForPrompt(String text, int maxLen) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String s = text.replace("\r", " ").replace("\n", " ").replaceAll("\\s+", " ").trim();
        if (s.length() <= maxLen) {
            return s;
        }
        return s.substring(0, Math.max(0, maxLen));
    }

    private long resolveRerankTimeoutMs() {
        long configured = voiceProperties.getRag().getLlmRerankTimeoutMs();
        long ollamaTimeout = voiceProperties.getOllama().getTimeoutMs();
        if (configured <= 0L) {
            return ollamaTimeout;
        }
        if (ollamaTimeout <= 0L) {
            return configured;
        }
        return Math.min(configured, ollamaTimeout);
    }

    private double totalScore(HybridScore s) {
        if (s == null) {
            return 0.0d;
        }
        double cross = (s.vectorRrf > 0.0d && s.keywordRrf > 0.0d) ? 0.20d : 0.0d;
        return s.titleRrf
                + s.vectorRrf
                + s.keywordRrf
                + (s.title * 0.75d)
                + (s.semantic * 0.25d)
                + (s.lexical * 0.35d)
                + cross;
    }

    private List<String> buildQueryVariants(String query) {
        String trimmed = query == null ? "" : query.trim();
        if (!StringUtils.hasText(trimmed)) {
            return List.of();
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        out.add(trimmed);

        String normalized = trimmed
                .replaceAll("[`*_#\\[\\]\\(\\){}<>|~]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (StringUtils.hasText(normalized)) {
            out.add(normalized);
        }

        String compact = normalized.replaceAll("[^\\p{IsHan}A-Za-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (StringUtils.hasText(compact)) {
            out.add(compact);
        }

        String noWhitespace = compact.replaceAll("\\s+", "");
        if (StringUtils.hasText(noWhitespace)) {
            out.add(noWhitespace);
        }
        return out.stream().limit(4).toList();
    }

    private List<String> extractSearchTerms(String query, List<String> variants) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (StringUtils.hasText(query)) {
            collectTerms(out, query);
        }
        if (variants != null) {
            for (String variant : variants) {
                collectTerms(out, variant);
            }
        }
        return out.stream().limit(8).toList();
    }

    private void collectTerms(LinkedHashSet<String> out, String text) {
        if (out == null || !StringUtils.hasText(text)) {
            return;
        }
        Matcher matcher = TERM_PATTERN.matcher(text);
        while (matcher.find()) {
            String term = matcher.group();
            if (!StringUtils.hasText(term)) {
                continue;
            }
            String t = term.trim();
            if (t.length() > 12) {
                out.add(t.substring(0, 6));
                out.add(t.substring(Math.max(0, t.length() - 6)));
            } else {
                out.add(t);
            }
            if (out.size() >= 12) {
                break;
            }
        }
    }

    private double lexicalScore(KbHit hit, List<String> terms) {
        if (hit == null || terms == null || terms.isEmpty()) {
            return 0.0d;
        }
        String source = (safe(hit.content) + " " + safe(hit.fileName) + " " + safe(hit.sectionTitle)).toLowerCase(Locale.ROOT);
        if (!StringUtils.hasText(source)) {
            return 0.0d;
        }
        int matched = 0;
        int maxLen = 1;
        for (String term : terms) {
            if (!StringUtils.hasText(term)) {
                continue;
            }
            String t = term.toLowerCase(Locale.ROOT);
            maxLen = Math.max(maxLen, t.length());
            if (source.contains(t)) {
                matched++;
            }
        }
        if (matched <= 0) {
            return 0.0d;
        }
        double coverage = (double) matched / (double) terms.size();
        double density = Math.min(1.0d, (double) matched * maxLen / (double) Math.max(20, source.length()));
        return coverage * 0.8d + density * 0.2d;
    }

    private double titleCandidateScore(String query, KbHit hit, List<String> terms) {
        if (hit == null) {
            return 0.0d;
        }
        double titleScore = textMatchScore(query, hit.sectionTitle);
        double fileScore = textMatchScore(query, hit.fileName) * 0.75d;
        double contentScore = lexicalScore(hit, terms) * 0.60d;
        return Math.max(titleScore, Math.max(fileScore, contentScore));
    }

    private double textMatchScore(String query, String target) {
        String q = normalizeMatchQuery(query);
        String t = normalizeMatchText(target);
        if (!StringUtils.hasText(q) || !StringUtils.hasText(t)) {
            return 0.0d;
        }
        if (t.equals(q)) {
            return 1.0d;
        }
        if (t.contains(q)) {
            return q.length() >= 2 ? 0.95d : 0.75d;
        }
        if (q.contains(t) && t.length() >= 2) {
            double coverage = (double) t.length() / (double) Math.max(1, q.length());
            return Math.min(0.90d, 0.70d + coverage * 0.20d);
        }
        return characterDice(q, t);
    }

    private String normalizeMatchQuery(String value) {
        String s = normalizeMatchText(value);
        if (!StringUtils.hasText(s)) {
            return "";
        }
        String[] fillers = {
                "\u8bf7\u95ee", "\u600e\u4e48", "\u600e\u6837", "\u5982\u4f55", "\u4ec0\u4e48",
                "\u54ea\u91cc", "\u5728\u54ea", "\u4e00\u4e0b", "\u5e2e\u6211", "\u6211\u60f3",
                "\u6211\u8981", "\u7684", "\u5417", "\u5462"
        };
        for (String filler : fillers) {
            s = s.replace(filler, "");
        }
        return s;
    }

    private String normalizeMatchText(String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        return value.toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{IsHan}A-Za-z0-9]+", "")
                .trim();
    }

    private double characterDice(String a, String b) {
        if (!StringUtils.hasText(a) || !StringUtils.hasText(b)) {
            return 0.0d;
        }
        if (a.length() < 2 || b.length() < 2) {
            return a.equals(b) ? 1.0d : 0.0d;
        }
        Set<String> aGrams = characterBigrams(a);
        Set<String> bGrams = characterBigrams(b);
        if (aGrams.isEmpty() || bGrams.isEmpty()) {
            return 0.0d;
        }
        int intersection = 0;
        for (String gram : aGrams) {
            if (bGrams.contains(gram)) {
                intersection++;
            }
        }
        return (2.0d * intersection) / (double) (aGrams.size() + bGrams.size());
    }

    private Set<String> characterBigrams(String value) {
        Set<String> out = new LinkedHashSet<>();
        for (int i = 0; i + 1 < value.length(); i++) {
            out.add(value.substring(i, i + 2));
        }
        return out;
    }

    private String formatReference(KbHit hit) {
        StringBuilder ref = new StringBuilder();
        if (StringUtils.hasText(hit.fileName)) {
            ref.append('[').append(safe(hit.fileName)).append(']');
        }
        if (StringUtils.hasText(hit.sectionTitle)) {
            if (ref.length() > 0) {
                ref.append(' ');
            }
            ref.append('(').append(safe(hit.sectionTitle)).append(')');
        }
        if (ref.length() > 0) {
            ref.append(' ');
        }
        ref.append(safe(hit.content));
        return ref.toString().trim();
    }

    private String buildHitKey(KbHit hit) {
        String sourcePath = safe(hit.sourcePath);
        String chunk = hit.chunkIndex == null ? "-1" : String.valueOf(hit.chunkIndex);
        String content = safe(hit.content);
        return sourcePath + "#" + chunk + "#" + content;
    }

    private int resolveCandidateLimit(int topK) {
        int multiplier = Math.max(1, voiceProperties.getRag().getCandidateMultiplier());
        int max = Math.max(topK, voiceProperties.getRag().getCandidateMax());
        int raw = Math.max(topK, topK * multiplier);
        int limit = Math.min(raw, max);
        return Math.max(topK, limit);
    }

    private List<KbHit> selectHits(List<KbHit> filtered, int topK) {
        if (!voiceProperties.getRag().isDiversifyByDocument()) {
            return filtered.stream().limit(topK).toList();
        }

        int maxPerDoc = Math.max(1, voiceProperties.getRag().getMaxPerDocument());

        Map<String, List<KbHit>> byDoc = new LinkedHashMap<>();
        for (KbHit hit : filtered) {
            if (hit == null) {
                continue;
            }
            String docKey = StringUtils.hasText(hit.sourcePath) ? hit.sourcePath.trim() : safe(hit.fileName);
            if (!StringUtils.hasText(docKey)) {
                docKey = "unknown";
            }
            byDoc.computeIfAbsent(docKey, ignored -> new ArrayList<>()).add(hit);
        }

        List<List<KbHit>> docLists = new ArrayList<>(byDoc.values());
        for (List<KbHit> list : docLists) {
            list.sort(Comparator.comparingDouble(h -> h.distance));
        }
        docLists.sort(Comparator.comparingDouble(list -> list.isEmpty() ? Double.MAX_VALUE : list.get(0).distance));

        List<KbHit> out = new ArrayList<>(Math.min(topK, filtered.size()));
        for (int i = 0; i < maxPerDoc && out.size() < topK; i++) {
            for (List<KbHit> list : docLists) {
                if (out.size() >= topK) {
                    break;
                }
                if (list.size() > i) {
                    out.add(list.get(i));
                }
            }
        }
        return out;
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private KbHit withDistance(KbHit hit, double distance) {
        return new KbHit(
                hit.content,
                hit.fileName,
                hit.sourcePath,
                hit.chunkIndex,
                hit.pageNumber,
                hit.sectionTitle,
                distance
        );
    }

    private RowMapper<KbHit> hitMapper() {
        return (rs, rowNum) -> new KbHit(
                rs.getString("content"),
                rs.getString("file_name"),
                rs.getString("source_path"),
                (Integer) rs.getObject("chunk_index"),
                (Integer) rs.getObject("page_number"),
                rs.getString("section_title"),
                rs.getDouble("distance")
        );
    }

    private RowMapper<KbHit> keywordHitMapper() {
        return (rs, rowNum) -> new KbHit(
                rs.getString("content"),
                rs.getString("file_name"),
                rs.getString("source_path"),
                (Integer) rs.getObject("chunk_index"),
                (Integer) rs.getObject("page_number"),
                rs.getString("section_title"),
                1.0d
        );
    }

    private static final class HybridScore {
        private double titleRrf;
        private double vectorRrf;
        private double keywordRrf;
        private double title;
        private double semantic;
        private double lexical;
    }

    private record KbHit(
            String content,
            String fileName,
            String sourcePath,
            Integer chunkIndex,
            Integer pageNumber,
            String sectionTitle,
            double distance
    ) {
    }
}
