package com.qtz.airporteast2.voice.kb.controller;

import com.qtz.airporteast2.voice.config.VoiceProperties;
import com.qtz.airporteast2.voice.kb.service.EmbeddingClient;
import com.qtz.airporteast2.voice.kb.service.KbDocsPathResolver;
import com.qtz.airporteast2.voice.kb.service.KbIngestionService;
import com.qtz.airporteast2.voice.kb.util.MarkdownSectionSplitter;
import com.qtz.airporteast2.voice.kb.util.TextChunker;
import com.qtz.airporteast2.voice.kb.util.TikaTextExtractor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/kb/diag")
@ConditionalOnProperty(name = "voice.rag.mode", havingValue = "vector")
public class KbDiagController {

    private static final Set<String> ALLOWED_EXT = Set.of("pdf", "doc", "docx", "txt", "md");

    private final VoiceProperties voiceProperties;
    private final EmbeddingClient embeddingClient;
    private final KbIngestionService ingestionService;
    private final KbDocsPathResolver docsPathResolver;
    private final JdbcTemplate jdbcTemplate;

    public KbDiagController(VoiceProperties voiceProperties,
                            EmbeddingClient embeddingClient,
                            KbIngestionService ingestionService,
                            KbDocsPathResolver docsPathResolver,
                            JdbcTemplate kbJdbcTemplate) {
        this.voiceProperties = voiceProperties;
        this.embeddingClient = embeddingClient;
        this.ingestionService = ingestionService;
        this.docsPathResolver = docsPathResolver;
        this.jdbcTemplate = kbJdbcTemplate;
    }

    @GetMapping("/status")
    public Map<String, Object> diagStatus() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("diagVersion", "kb-diag-20260228-1");
        out.put("mode", voiceProperties.getRag().getMode());
        out.put("docsPath", voiceProperties.getRag().getDocsPath());
        out.put("resolvedDocsPath", docsPathResolver.resolveRoot().toString());
        out.put("watchEnabled", voiceProperties.getRag().isWatchEnabled());
        out.put("embeddingModel", voiceProperties.getRag().getEmbeddingModel());
        out.put("embeddingDimensions", voiceProperties.getRag().getEmbeddingDimensions());
        out.put("embeddingAvailable", embeddingClient.isAvailable());
        out.put("ollamaBaseUrl", voiceProperties.getOllama().getBaseUrl());
        out.put("ollamaEmbeddingsPath", voiceProperties.getOllama().getEmbeddingsPath());
        out.put("ollamaTimeoutMs", voiceProperties.getOllama().getTimeoutMs());
        out.put("chunkSize", voiceProperties.getRag().getChunkSize());
        out.put("chunkOverlap", voiceProperties.getRag().getChunkOverlap());
        return out;
    }

    @GetMapping("/list")
    public Mono<List<String>> list(@RequestParam(value = "limit", defaultValue = "20") int limit) {
        return Mono.fromCallable(() -> listBlocking(limit))
                .subscribeOn(Schedulers.boundedElastic());
    }

    @GetMapping("/extract")
    public Mono<Map<String, Object>> extract(@RequestParam("rel") String rel) {
        return Mono.fromCallable(() -> extractBlocking(rel))
                .subscribeOn(Schedulers.boundedElastic());
    }

    @GetMapping("/embed")
    public Mono<Map<String, Object>> embed(@RequestParam("text") String text) {
        return Mono.fromCallable(() -> embedBlocking(text))
                .subscribeOn(Schedulers.boundedElastic());
    }

    @GetMapping("/embed-chunk")
    public Mono<Map<String, Object>> embedChunk(@RequestParam("rel") String rel,
                                                @RequestParam(value = "index", defaultValue = "0") int index,
                                                @RequestParam(value = "maxLen", defaultValue = "0") int maxLen,
                                                @RequestParam(value = "normalize", defaultValue = "false") boolean normalize) {
        return Mono.fromCallable(() -> embedChunkBlocking(rel, index, maxLen, normalize))
                .subscribeOn(Schedulers.boundedElastic());
    }

    @GetMapping("/upsert")
    public Mono<Map<String, Object>> upsert(@RequestParam("rel") String rel,
                                            @RequestParam(value = "force", defaultValue = "false") boolean force) {
        return Mono.fromCallable(() -> upsertBlocking(rel, force))
                .subscribeOn(Schedulers.boundedElastic());
    }

    @GetMapping("/schema")
    public Mono<Map<String, Object>> schema() {
        return Mono.fromCallable(this::schemaBlocking)
                .subscribeOn(Schedulers.boundedElastic());
    }

    private List<String> listBlocking(int limit) {
        Path root = docsPathResolver.resolveRoot();
        if (!Files.exists(root)) {
            return List.of();
        }
        int max = Math.max(1, Math.min(limit, 200));
        try (var stream = Files.walk(root)) {
            return stream.filter(Files::isRegularFile)
                    .map(p -> root.relativize(p.toAbsolutePath().normalize()).toString())
                    .filter(this::isAllowedRel)
                    .limit(max)
                    .toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    private Map<String, Object> extractBlocking(String rel) {
        Map<String, Object> out = new LinkedHashMap<>();
        Path root = docsPathResolver.resolveRoot();
        if (!Files.exists(root)) {
            out.put("error", "docs path not found");
            return out;
        }
        Path resolved = root.resolve(rel).toAbsolutePath().normalize();
        if (!resolved.startsWith(root)) {
            out.put("error", "invalid rel path");
            return out;
        }
        if (!Files.exists(resolved) || !Files.isRegularFile(resolved)) {
            out.put("error", "file not found");
            return out;
        }
        String fileName = resolved.getFileName().toString();
        String ext = extOf(fileName);
        if (!ALLOWED_EXT.contains(ext)) {
            out.put("error", "unsupported extension: " + ext);
            return out;
        }

        String text = extractText(resolved, ext);
        List<DiagChunk> chunks = buildDiagChunks(text, ext);

        out.put("rel", rel);
        out.put("ext", ext);
        out.put("textLength", text == null ? 0 : text.length());
        out.put("chunkCount", chunks.size());
        out.put("preview", preview(text, 240));
        out.put("firstChunkPreview", chunks.isEmpty() ? "" : preview(chunks.get(0).content(), 240));
        if ("md".equals(ext)) {
            List<MarkdownSectionSplitter.MarkdownSection> sections = MarkdownSectionSplitter.split(
                    text,
                    voiceProperties.getRag().getChunkSize(),
                    voiceProperties.getRag().getChunkOverlap());
            out.put("markdownSectionCount", sections.size());
            out.put("firstMarkdownSectionTitle", sections.isEmpty() ? "" : sections.get(0).titlePath());
            out.put("firstMarkdownSectionPreview", sections.isEmpty() ? "" : preview(sections.get(0).content(), 240));
        }
        return out;
    }

    private Map<String, Object> embedBlocking(String text) {
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            double[] vec = embeddingClient.embed(text).block();
            int dims = vec == null ? 0 : vec.length;
            out.put("dims", dims);
            out.put("expectedDims", voiceProperties.getRag().getEmbeddingDimensions());
            out.put("sample", dims <= 0 ? List.of() : List.of(vec[0], vec[Math.min(1, dims - 1)], vec[Math.min(2, dims - 1)]));
        } catch (Exception e) {
            out.put("error", e.getMessage());
        }
        return out;
    }

    private Map<String, Object> embedChunkBlocking(String rel, int index, int maxLen, boolean normalize) {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> extracted = extractBlocking(rel);
        out.put("rel", rel);
        if (extracted.containsKey("error")) {
            out.putAll(extracted);
            return out;
        }

        Path root = docsPathResolver.resolveRoot();
        Path resolved = root.resolve(rel).toAbsolutePath().normalize();
        String fileName = resolved.getFileName().toString();
        String ext = extOf(fileName);
        String text = extractText(resolved, ext);
        List<DiagChunk> chunks = buildDiagChunks(text, ext);
        if (chunks.isEmpty()) {
            out.put("error", "no chunks");
            return out;
        }
        int idx = Math.max(0, Math.min(index, chunks.size() - 1));
        DiagChunk selected = chunks.get(idx);
        String chunk = selected.content();
        if (normalize) {
            chunk = chunk.replace("\r", "\n").replaceAll("\\n{3,}", "\n\n").replaceAll("[ \\t\\x0B\\f]+", " ").trim();
        }
        if (maxLen > 0 && chunk.length() > maxLen) {
            chunk = chunk.substring(0, maxLen);
        }
        out.put("chunkIndex", idx);
        out.put("chunkLength", chunk.length());
        out.put("chunkPreview", preview(chunk, 240));
        out.put("sectionTitle", selected.sectionTitle());
        out.put("totalChunks", chunks.size());
        out.put("normalize", normalize);
        out.put("maxLen", maxLen);
        out.putAll(embedBlocking(chunk));
        return out;
    }

    private Map<String, Object> upsertBlocking(String rel, boolean force) {
        Map<String, Object> out = new LinkedHashMap<>();
        Path root = docsPathResolver.resolveRoot();
        if (!Files.exists(root)) {
            out.put("error", "docs path not found");
            return out;
        }
        Path resolved = root.resolve(rel).toAbsolutePath().normalize();
        if (!resolved.startsWith(root)) {
            out.put("error", "invalid rel path");
            return out;
        }
        KbIngestionService.KbUpsertResult r = ingestionService.upsertFile(resolved, force);
        out.put("rel", rel);
        out.put("status", r.status().name());
        out.put("chunks", r.chunks());
        out.put("message", r.message());
        out.put("kb", ingestionService.status());
        return out;
    }

    private Map<String, Object> schemaBlocking() {
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            Boolean vectorExt = jdbcTemplate.queryForObject("SELECT EXISTS(SELECT 1 FROM pg_extension WHERE extname='vector')", Boolean.class);
            out.put("vectorExtension", vectorExt != null && vectorExt);
        } catch (Exception e) {
            out.put("vectorExtension", "unknown: " + e.getMessage());
        }
        out.put("kb_document_columns", describeTable("kb_document"));
        out.put("kb_chunk_columns", describeTable("kb_chunk"));
        return out;
    }

    private List<Map<String, Object>> describeTable(String table) {
        try {
            return jdbcTemplate.queryForList("""
                    SELECT column_name, data_type, udt_name, is_nullable
                    FROM information_schema.columns
                    WHERE table_schema='public' AND table_name=?
                    ORDER BY ordinal_position
                    """, table);
        } catch (Exception e) {
            return List.of(Map.of("error", e.getMessage()));
        }
    }

    private String extractText(Path file, String ext) {
        if ("txt".equals(ext) || "md".equals(ext)) {
            try {
                return Files.readString(file, StandardCharsets.UTF_8);
            } catch (Exception e) {
                return TikaTextExtractor.extractText(file);
            }
        }
        return TikaTextExtractor.extractText(file);
    }

    private List<DiagChunk> buildDiagChunks(String text, String ext) {
        int chunkSize = voiceProperties.getRag().getChunkSize();
        int chunkOverlap = voiceProperties.getRag().getChunkOverlap();
        if ("md".equals(ext)) {
            List<MarkdownSectionSplitter.MarkdownSection> sections =
                    MarkdownSectionSplitter.split(text, chunkSize, chunkOverlap);
            if (!sections.isEmpty()) {
                return sections.stream()
                        .map(section -> new DiagChunk(section.content(), section.titlePath()))
                        .toList();
            }
        }
        return TextChunker.chunk(text, chunkSize, chunkOverlap).stream()
                .map(chunk -> new DiagChunk(chunk, ""))
                .toList();
    }

    private String extOf(String filename) {
        if (!StringUtils.hasText(filename)) {
            return "";
        }
        int idx = filename.lastIndexOf('.');
        if (idx < 0) {
            return "";
        }
        return filename.substring(idx + 1).toLowerCase(Locale.ROOT);
    }

    private boolean isAllowedRel(String rel) {
        if (!StringUtils.hasText(rel)) {
            return false;
        }
        int idx = rel.lastIndexOf('.');
        if (idx < 0) {
            return false;
        }
        String ext = rel.substring(idx + 1).toLowerCase(Locale.ROOT);
        return ALLOWED_EXT.contains(ext);
    }

    private String preview(String text, int maxLen) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String t = text.replace("\r", "\n").trim();
        if (t.length() <= maxLen) {
            return t;
        }
        return t.substring(0, maxLen);
    }

    private record DiagChunk(String content, String sectionTitle) {
    }
}
