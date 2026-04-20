package com.qtz.airporteast2.voice.kb.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.voice.config.VoiceProperties;
import com.qtz.airporteast2.voice.kb.service.EmbeddingClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

@Service
@ConditionalOnProperty(name = "voice.rag.mode", havingValue = "vector")
public class OllamaEmbeddingClient implements EmbeddingClient {

    private static final Logger log = LoggerFactory.getLogger(OllamaEmbeddingClient.class);
    private static final int EMBED_INPUT_MAX_CHARS = 2000;
    private static final int EMBED_SEGMENT_CHARS = 60;
    private static final int EMBED_SEGMENT_OVERLAP = 10;
    private static final int EMBED_FALLBACK_SEGMENT_CHARS = 40;
    private static final int EMBED_FALLBACK_SEGMENT_OVERLAP = 8;
    private static final int EMBED_FALLBACK_MAX_DEPTH = 3;
    private static final int EMBED_REQUEST_RETRIES = 2;
    private static final long EMBED_RETRY_DELAY_MS = 120L;

    private final VoiceProperties voiceProperties;
    private final WebClient webClient;
    private final ObjectMapper objectMapper;

    public OllamaEmbeddingClient(VoiceProperties voiceProperties,
                                 WebClient.Builder voiceWebClientBuilder,
                                 ObjectMapper objectMapper) {
        this.voiceProperties = voiceProperties;
        this.webClient = voiceWebClientBuilder.build();
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<double[]> embed(String text) {
        if (!isAvailable()) {
            return Mono.error(new IllegalStateException("Embedding service not configured"));
        }
        if (!StringUtils.hasText(text)) {
            return Mono.error(new IllegalArgumentException("Text is empty"));
        }

        int expectedDims = voiceProperties.getRag().getEmbeddingDimensions();
        String normalized = normalizeInput(text);
        List<String> segments = splitInput(normalized);
        if (segments.isEmpty()) {
            return Mono.error(new IllegalArgumentException("Text is empty after normalize"));
        }

        Mono<double[]> embeddingMono = segments.size() == 1
                ? embedSingle(segments.get(0))
                : Flux.fromIterable(segments)
                .concatMap(this::embedSingle)
                .collectList()
                .flatMap(this::mergeEmbeddings);

        return embeddingMono
                .map(vec -> {
                    if (expectedDims > 0 && vec.length != expectedDims) {
                        throw new IllegalStateException("Embedding dims mismatch, expected=" + expectedDims + " actual=" + vec.length);
                    }
                    return vec;
                });
    }

    @Override
    public boolean isAvailable() {
        return StringUtils.hasText(voiceProperties.getOllama().getBaseUrl())
                && StringUtils.hasText(voiceProperties.getRag().getEmbeddingModel());
    }

    private Mono<double[]> embedSingle(String input) {
        return embedSingle(input, 0);
    }

    private Mono<double[]> embedSingle(String input, int fallbackDepth) {
        List<String> candidates = buildCandidates(input);
        AtomicReference<String> lastError = new AtomicReference<>("no attempt");
        Mono<double[]> attemptMono = Flux.fromIterable(candidates)
                .concatMap(candidate -> requestEmbedding(candidate)
                        .doOnError(ex -> {
                            String msg = StringUtils.hasText(ex.getMessage()) ? ex.getMessage() : ex.getClass().getSimpleName();
                            lastError.set(msg);
                        })
                        .onErrorResume(ex -> Mono.empty()))
                .next()
                .switchIfEmpty(Mono.defer(() -> Mono.error(new IllegalStateException(
                        "Ollama embedding request failed: " + lastError.get()))));
        return attemptMono.onErrorResume(ex -> fallbackEmbedBySplit(input, fallbackDepth, ex));
    }

    private Mono<double[]> fallbackEmbedBySplit(String input, int fallbackDepth, Throwable original) {
        if (!StringUtils.hasText(input)
                || fallbackDepth >= EMBED_FALLBACK_MAX_DEPTH
                || input.length() <= EMBED_FALLBACK_SEGMENT_CHARS) {
            return Mono.error(original);
        }
        List<String> parts = splitBySize(input, EMBED_FALLBACK_SEGMENT_CHARS, EMBED_FALLBACK_SEGMENT_OVERLAP);
        if (parts.size() <= 1) {
            return Mono.error(original);
        }
        return Flux.fromIterable(parts)
                .concatMap(part -> embedSingle(part, fallbackDepth + 1))
                .collectList()
                .flatMap(this::mergeEmbeddings);
    }

    private Mono<double[]> requestEmbedding(String input) {
        String url = buildEmbeddingsUrl();
        String fallbackUrl = fallbackEmbedUrl(url);
        String model = voiceProperties.getRag().getEmbeddingModel();
        AtomicReference<String> lastError = new AtomicReference<>("no attempt");

        Mono<double[]> a1 = attempt("embeddings/prompt", url, bodyPrompt(model, input), lastError);
        Mono<double[]> a2 = attempt("embeddings/input", url, bodyInput(model, input), lastError);
        Mono<double[]> a3 = attempt("embed/input", fallbackUrl, bodyInput(model, input), lastError);
        Mono<double[]> a4 = attempt("embed/prompt", fallbackUrl, bodyPrompt(model, input), lastError);
        Mono<double[]> a5 = attempt("embed/input[]", fallbackUrl, bodyEmbedInputArray(model, input), lastError);

        return a1
                .switchIfEmpty(a2)
                .switchIfEmpty(a3)
                .switchIfEmpty(a4)
                .switchIfEmpty(a5)
                .switchIfEmpty(Mono.defer(() -> Mono.error(new IllegalStateException(
                        "Ollama embedding request failed: " + lastError.get()))));
    }

    private Mono<double[]> attempt(String label, String url, Map<String, Object> body, AtomicReference<String> lastError) {
        if (!StringUtils.hasText(url)) {
            return Mono.empty();
        }
        return requestEmbeddingStrict(url, body)
                .onErrorResume(ex -> {
                    String msg = explainError(ex);
                    lastError.set(label + " -> " + msg);
                    return Mono.empty();
                });
    }

    private Mono<double[]> requestEmbeddingStrict(String url, Map<String, Object> body) {
        return webClient.post()
                .uri(url)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchangeToMono(resp -> resp.bodyToMono(String.class)
                        .defaultIfEmpty("")
                        .map(bodyText -> new HttpBody(resp.statusCode().value(), bodyText)))
                .timeout(Duration.ofMillis(voiceProperties.getOllama().getTimeoutMs()))
                .flatMap(http -> {
                    if (http.status < 200 || http.status >= 300) {
                        return Mono.error(new IllegalStateException("http " + http.status + " " + trimBody(http.body)));
                    }
                    if (!StringUtils.hasText(http.body)) {
                        return Mono.error(new IllegalStateException("empty response body"));
                    }
                    try {
                        JsonNode json = objectMapper.readTree(http.body);
                        double[] vec = parseEmbedding(json);
                        if (vec.length != 0) {
                            return Mono.just(vec);
                        }
                        String err = json.path("error").asText("");
                        if (!StringUtils.hasText(err)) {
                            err = json.path("message").asText("");
                        }
                        if (StringUtils.hasText(err)) {
                            return Mono.error(new IllegalStateException("ollama error: " + trimBody(err)));
                        }
                        return Mono.error(new IllegalStateException("empty embedding in response"));
                    } catch (Exception e) {
                        return Mono.error(new IllegalStateException("invalid json: " + e.getMessage()));
                    }
                })
                .retryWhen(Retry.fixedDelay(EMBED_REQUEST_RETRIES, Duration.ofMillis(EMBED_RETRY_DELAY_MS))
                        .filter(this::isRetryableEmbeddingError));
    }

    private double[] parseEmbedding(JsonNode json) {
        if (json == null) {
            return new double[0];
        }
        JsonNode embedding = json.path("embedding");
        if (embedding.isArray() && !embedding.isEmpty()) {
            return toVector(embedding);
        }
        JsonNode embeddings = json.path("embeddings");
        if (embeddings.isArray() && !embeddings.isEmpty()) {
            JsonNode first = embeddings.get(0);
            if (first != null && first.isArray() && !first.isEmpty()) {
                return toVector(first);
            }
        }
        return new double[0];
    }

    private double[] toVector(JsonNode arrayNode) {
        double[] out = new double[arrayNode.size()];
        for (int i = 0; i < arrayNode.size(); i++) {
            out[i] = arrayNode.get(i).asDouble(0.0d);
        }
        return out;
    }

    private String normalizeInput(String text) {
        String trimmed = text.trim();
        if (trimmed.length() <= EMBED_INPUT_MAX_CHARS) {
            return trimmed;
        }
        return trimmed.substring(0, EMBED_INPUT_MAX_CHARS);
    }

    private List<String> splitInput(String text) {
        return splitBySize(text, EMBED_SEGMENT_CHARS, EMBED_SEGMENT_OVERLAP);
    }

    private List<String> splitBySize(String text, int maxChars, int overlapChars) {
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        int max = Math.max(1, maxChars);
        int overlap = Math.max(0, Math.min(overlapChars, max - 1));
        int step = max - overlap;

        List<String> out = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(text.length(), start + max);
            String part = text.substring(start, end).trim();
            if (StringUtils.hasText(part)) {
                out.add(part);
            }
            if (end >= text.length()) {
                break;
            }
            start += step;
        }
        return out;
    }

    private List<String> buildCandidates(String input) {
        if (!StringUtils.hasText(input)) {
            return List.of();
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        String trimmed = input.trim();
        if (StringUtils.hasText(trimmed)) {
            out.add(trimmed);
        }
        String sanitized = sanitizeForEmbedding(trimmed);
        if (StringUtils.hasText(sanitized)) {
            out.add(sanitized);
        }
        String noWhitespace = trimmed.replaceAll("\\s+", "");
        if (StringUtils.hasText(noWhitespace)) {
            out.add(noWhitespace);
        }
        String compact = trimmed.replaceAll("[^\\p{IsHan}A-Za-z0-9]", "");
        if (StringUtils.hasText(compact)) {
            out.add(compact);
        }
        return new ArrayList<>(out);
    }

    private String sanitizeForEmbedding(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String s = text;
        s = s.replaceAll("https?://\\S+", " ");
        s = s.replaceAll("www\\.[^\\s\\)\\]]+", " ");
        s = s.replaceAll("<[^>]*>", " ");
        s = s.replaceAll("[\\*`#>\\[\\]\\(\\)_\\-]+", " ");
        s = s.replaceAll("[^\\p{IsHan}A-Za-z0-9\\s]", " ");
        s = s.replaceAll("\\s+", " ").trim();
        return s;
    }

    private Mono<double[]> mergeEmbeddings(List<double[]> vectors) {
        if (vectors == null || vectors.isEmpty()) {
            return Mono.error(new IllegalStateException("No segment embeddings generated"));
        }
        int dims = vectors.get(0) == null ? 0 : vectors.get(0).length;
        if (dims <= 0) {
            return Mono.error(new IllegalStateException("Invalid embedding dimensions: 0"));
        }

        double[] merged = new double[dims];
        for (double[] vec : vectors) {
            if (vec == null || vec.length != dims) {
                return Mono.error(new IllegalStateException("Embedding dims mismatch between segments"));
            }
            for (int i = 0; i < dims; i++) {
                merged[i] += vec[i];
            }
        }
        for (int i = 0; i < dims; i++) {
            merged[i] /= vectors.size();
        }
        return Mono.just(merged);
    }

    private Map<String, Object> bodyPrompt(String model, String prompt) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("prompt", prompt);
        return body;
    }

    private Map<String, Object> bodyInput(String model, String input) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("input", input);
        return body;
    }

    private Map<String, Object> bodyEmbedInputArray(String model, String input) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("input", List.of(input));
        return body;
    }

    private String buildEmbeddingsUrl() {
        String base = trimTrailingSlash(voiceProperties.getOllama().getBaseUrl());
        String path = ensureLeadingSlash(voiceProperties.getOllama().getEmbeddingsPath());
        if (base.endsWith("/api") && path.startsWith("/api/")) {
            path = path.substring(4);
        }
        return base + path;
    }

    private String fallbackEmbedUrl(String currentUrl) {
        if (!StringUtils.hasText(currentUrl)) {
            return "";
        }
        if (currentUrl.endsWith("/api/embeddings")) {
            return currentUrl.substring(0, currentUrl.length() - "/api/embeddings".length()) + "/api/embed";
        }
        if (currentUrl.endsWith("/embeddings")) {
            return currentUrl.substring(0, currentUrl.length() - "/embeddings".length()) + "/embed";
        }
        return "";
    }

    private String trimTrailingSlash(String value) {
        if (value == null) {
            return "";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private String ensureLeadingSlash(String value) {
        if (!StringUtils.hasText(value)) {
            return "/api/embeddings";
        }
        return value.startsWith("/") ? value : "/" + value;
    }

    private String trimBody(String body) {
        if (!StringUtils.hasText(body)) {
            return "";
        }
        String s = body.replace("\r", "").replace("\n", " ").trim();
        if (s.length() <= 240) {
            return s;
        }
        return s.substring(0, 240);
    }

    private boolean isRetryableEmbeddingError(Throwable ex) {
        if (ex == null) {
            return false;
        }
        String msg = explainError(ex);
        if (!StringUtils.hasText(msg)) {
            return false;
        }
        String m = msg.toLowerCase(java.util.Locale.ROOT);
        return m.contains("http 500")
                || m.contains("empty embedding in response")
                || m.contains("invalid json")
                || m.contains("timed out")
                || m.contains("connection reset")
                || m.contains("broken pipe");
    }

    private String explainError(Throwable ex) {
        if (ex == null) {
            return "unknown";
        }
        String msg = ex.getMessage();
        if (!StringUtils.hasText(msg)) {
            msg = ex.getClass().getSimpleName();
        }
        Throwable root = rootCause(ex);
        String rootMsg = root == null ? "" : root.getMessage();
        if (StringUtils.hasText(rootMsg)
                && !rootMsg.equals(msg)
                && msg.toLowerCase(java.util.Locale.ROOT).contains("retries exhausted")) {
            return msg + ", root=" + trimBody(rootMsg);
        }
        return msg;
    }

    private Throwable rootCause(Throwable ex) {
        Throwable cur = ex;
        while (cur != null && cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        return cur == null ? ex : cur;
    }

    private record HttpBody(int status, String body) {
    }
}
