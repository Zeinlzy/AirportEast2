package com.qtz.airporteast2.voice.kb.service;

import com.qtz.airporteast2.voice.config.VoiceProperties;
import com.qtz.airporteast2.voice.kb.util.HashUtil;
import com.qtz.airporteast2.voice.kb.util.MarkdownSectionSplitter;
import com.qtz.airporteast2.voice.kb.util.TextChunker;
import com.qtz.airporteast2.voice.kb.util.TikaTextExtractor;
import com.qtz.airporteast2.voice.kb.util.VectorFormatUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@ConditionalOnProperty(name = "voice.rag.mode", havingValue = "vector")
public class KbIngestionService {

    private static final Logger log = LoggerFactory.getLogger(KbIngestionService.class);
    private static final Set<String> DEFAULT_EXT = Set.of("pdf", "doc", "docx", "txt", "md", "html", "htm", "xls", "xlsx", "ppt", "pptx");

    private final VoiceProperties voiceProperties;
    private final JdbcTemplate jdbcTemplate;
    private final EmbeddingClient embeddingClient;
    private final KbDocsPathResolver docsPathResolver;
    private final TransactionTemplate txTemplate;

    private volatile Instant lastIndexTime = null;

    public KbIngestionService(VoiceProperties voiceProperties,
                              JdbcTemplate kbJdbcTemplate,
                              EmbeddingClient embeddingClient,
                              KbDocsPathResolver docsPathResolver,
                              @Qualifier("kbTransactionManager") PlatformTransactionManager transactionManager) {
        this.voiceProperties = voiceProperties;
        this.jdbcTemplate = kbJdbcTemplate;
        this.embeddingClient = embeddingClient;
        this.docsPathResolver = docsPathResolver;
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    public KbIndexReport reindex(boolean force) {
        Path root = docsPathResolver.resolveRoot();
        if (!Files.exists(root)) {
            throw new IllegalStateException("docs path not found: " + root);
        }

        List<Path> files = listFiles(root, DEFAULT_EXT);
        int prunedDocs = pruneMissingDocuments(root, files);
        int indexedDocs = 0;
        int skippedDocs = 0;
        int failedDocs = 0;
        int totalChunks = 0;

        for (Path file : files) {
            try {
                KbUpsertResult result = upsertFile(file, force);
                if (result.status == UpsertStatus.SKIPPED) {
                    skippedDocs++;
                } else if (result.status == UpsertStatus.INDEXED) {
                    indexedDocs++;
                    totalChunks += result.chunks;
                } else {
                    failedDocs++;
                    log.warn("KB ingest failed: file={}, reason={}", file, result.message);
                }
            } catch (Exception ex) {
                failedDocs++;
                log.warn("KB ingest failed: file={}, error={}", file, ex.getMessage());
            }
        }

        lastIndexTime = Instant.now();
        if (prunedDocs > 0) {
            log.info("KB pruned stale documents: count={}", prunedDocs);
        }
        return new KbIndexReport(files.size(), indexedDocs, skippedDocs, failedDocs, totalChunks, lastIndexTime.toString());
    }

    public KbStatus status() {
        Integer docCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM kb_document", Integer.class);
        Integer chunkCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM kb_chunk", Integer.class);
        return new KbStatus(docCount == null ? 0 : docCount,
                chunkCount == null ? 0 : chunkCount,
                lastIndexTime == null ? "" : lastIndexTime.toString(),
                docsPathResolver.resolveRoot().toString(),
                voiceProperties.getRag().getEmbeddingModel(),
                voiceProperties.getRag().getEmbeddingDimensions());
    }

    public KbUpsertResult upsertFile(Path file, boolean force) {
        if (file == null) {
            return new KbUpsertResult(UpsertStatus.FAILED, 0, "");
        }
        if (!Files.exists(file) || !Files.isRegularFile(file)) {
            return new KbUpsertResult(UpsertStatus.FAILED, 0, "file not found");
        }

        String fileName = file.getFileName().toString();
        String ext = extOf(fileName);
        if (!DEFAULT_EXT.contains(ext)) {
            return new KbUpsertResult(UpsertStatus.SKIPPED, 0, "unsupported extension");
        }

        waitForStable(file);

        String sourcePath = file.toAbsolutePath().toString();
        long size = safeSize(file);
        String sha = HashUtil.sha256Hex(file);
        KbDocument existing = findDocumentBySourcePath(sourcePath);
        if (!force && existing != null && sha.equalsIgnoreCase(existing.fileSha256) && countChunksByDocument(existing.id) > 0) {
            return new KbUpsertResult(UpsertStatus.SKIPPED, 0, "unchanged");
        }

        String text = extractText(file, ext);
        List<ChunkDraft> chunks = buildChunks(text, ext);
        if (chunks.isEmpty()) {
            return new KbUpsertResult(UpsertStatus.FAILED, 0, "no extractable text chunks");
        }

        List<ChunkToInsert> prepared = new ArrayList<>();
        int failedChunkEmbeddings = 0;
        for (int i = 0; i < chunks.size(); i++) {
            ChunkDraft chunk = chunks.get(i);
            try {
                double[] vec = embeddingClient.embed(chunk.content()).block();
                if (vec == null || vec.length == 0) {
                    failedChunkEmbeddings++;
                    continue;
                }
                prepared.add(new ChunkToInsert(i, chunk.content(), HashUtil.sha256Hex(chunk.content()), chunk.sectionTitle(), vec));
            } catch (Exception ex) {
                failedChunkEmbeddings++;
                log.debug("KB embedding failed, skip chunk. file={}, chunkIndex={}, error={}", sourcePath, i, ex.getMessage());
            }
        }

        if (prepared.isEmpty()) {
            return new KbUpsertResult(UpsertStatus.FAILED, 0, "no embeddings generated, failedChunks=" + failedChunkEmbeddings);
        }
        if (failedChunkEmbeddings > 0) {
            log.warn("KB embedding partially failed: file={}, totalChunks={}, failedChunks={}, indexedChunks={}", sourcePath, chunks.size(), failedChunkEmbeddings, prepared.size());
        }

        try {
            persistDocumentAndChunks(existing, sourcePath, fileName, ext, sha, size, voiceProperties.getRag().getEmbeddingModel(), prepared);
        } catch (DataAccessException dae) {
            return new KbUpsertResult(UpsertStatus.FAILED, 0, "db persist failed: " + dae.getMostSpecificCause().getMessage());
        } catch (Exception ex) {
            return new KbUpsertResult(UpsertStatus.FAILED, 0, "db persist failed: " + ex.getMessage());
        }

        lastIndexTime = Instant.now();
        return new KbUpsertResult(UpsertStatus.INDEXED, prepared.size(), "");
    }

    private void persistDocumentAndChunks(KbDocument existing,
                                          String sourcePath,
                                          String fileName,
                                          String ext,
                                          String sha,
                                          long size,
                                          String embeddingModel,
                                          List<ChunkToInsert> prepared) {
        txTemplate.executeWithoutResult(status -> {
            UUID docId = existing != null ? existing.id : UUID.randomUUID();
            if (existing != null) {
                deleteDocument(existing.id);
            }
            insertDocument(docId, sourcePath, fileName, ext, sha, size);
            for (ChunkToInsert chunk : prepared) {
                insertChunk(UUID.randomUUID(), docId, chunk.chunkIndex, chunk.content, chunk.contentSha, chunk.sectionTitle, embeddingModel, chunk.embedding);
            }
        });
    }

    public boolean deleteByPath(Path file) {
        return file != null && deleteBySourcePath(file.toAbsolutePath().toString());
    }

    public boolean deleteBySourcePath(String sourcePath) {
        if (!StringUtils.hasText(sourcePath)) {
            return false;
        }
        KbDocument existing = findDocumentBySourcePath(sourcePath);
        if (existing == null) {
            return false;
        }
        deleteDocument(existing.id);
        lastIndexTime = Instant.now();
        return true;
    }

    private String extractText(Path file, String ext) {
        if ("txt".equals(ext) || "md".equals(ext)) {
            try {
                return Files.readString(file, StandardCharsets.UTF_8);
            } catch (Exception ex) {
                return TikaTextExtractor.extractText(file);
            }
        }
        return TikaTextExtractor.extractText(file);
    }

    private List<ChunkDraft> buildChunks(String text, String ext) {
        int chunkSize = voiceProperties.getRag().getChunkSize();
        int chunkOverlap = voiceProperties.getRag().getChunkOverlap();
        if ("md".equals(ext)) {
            List<MarkdownSectionSplitter.MarkdownSection> sections =
                    MarkdownSectionSplitter.split(text, chunkSize, chunkOverlap);
            if (!sections.isEmpty()) {
                return sections.stream()
                        .map(section -> new ChunkDraft(section.content(), section.titlePath()))
                        .toList();
            }
        }
        return TextChunker.chunk(text, chunkSize, chunkOverlap).stream()
                .map(chunk -> new ChunkDraft(chunk, ""))
                .toList();
    }

    private List<Path> listFiles(Path root, Set<String> exts) {
        Set<String> allowed = new HashSet<>(exts);
        List<Path> out = new ArrayList<>();
        try (var stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile).forEach(path -> {
                if (allowed.contains(extOf(path.getFileName().toString()))) {
                    out.add(path);
                }
            });
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to scan docs path: " + root, ex);
        }
        return out;
    }

    private String extOf(String filename) {
        if (!StringUtils.hasText(filename)) {
            return "";
        }
        int idx = filename.lastIndexOf('.');
        return idx < 0 ? "" : filename.substring(idx + 1).toLowerCase(Locale.ROOT);
    }

    private KbDocument findDocumentBySourcePath(String sourcePath) {
        List<KbDocument> list = jdbcTemplate.query("SELECT id, file_sha256 FROM kb_document WHERE source_path = ?", docMapper(), sourcePath);
        return list.isEmpty() ? null : list.get(0);
    }

    private void deleteDocument(UUID id) {
        jdbcTemplate.update("DELETE FROM kb_document WHERE id = ?", id);
    }

    private int countChunksByDocument(UUID documentId) {
        if (documentId == null) {
            return 0;
        }
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM kb_chunk WHERE document_id = ?", Integer.class, documentId);
        return count == null ? 0 : count;
    }

    private void insertDocument(UUID id, String sourcePath, String fileName, String fileExt, String fileSha, long sizeBytes) {
        jdbcTemplate.update("""
                INSERT INTO kb_document
                (id, source_path, file_name, file_ext, file_sha256, file_size_bytes, updated_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?, now(), now())
                """, id, sourcePath, fileName, fileExt, fileSha, sizeBytes);
    }

    private void insertChunk(UUID id,
                             UUID documentId,
                             int chunkIndex,
                             String content,
                             String contentSha,
                             String sectionTitle,
                             String embeddingModel,
                             double[] embedding) {
        jdbcTemplate.update("""
                INSERT INTO kb_chunk
                (id, document_id, chunk_index, content, content_sha256, page_number, section_title, embedding_model, embedding, created_at)
                VALUES (?, ?, ?, ?, ?, NULL, ?, ?, ?, now())
                """, id, documentId, chunkIndex, content, contentSha, sectionTitle, embeddingModel, VectorFormatUtil.toPgVector(embedding));
    }

    private RowMapper<KbDocument> docMapper() {
        return (rs, rowNum) -> new KbDocument(UUID.fromString(rs.getString("id")), rs.getString("file_sha256"));
    }

    public enum UpsertStatus { INDEXED, SKIPPED, FAILED }

    public record KbUpsertResult(UpsertStatus status, int chunks, String message) { }
    public record KbIndexReport(int totalFiles, int indexedDocs, int skippedDocs, int failedDocs, int totalChunks, String indexedAt) { }
    public record KbStatus(int documentCount, int chunkCount, String lastIndexTime, String docsPath, String embeddingModel, int embeddingDimensions) { }

    private record KbDocument(UUID id, String fileSha256) { }
    private record ChunkDraft(String content, String sectionTitle) { }
    private record ChunkToInsert(int chunkIndex, String content, String contentSha, String sectionTitle, double[] embedding) { }

    private void waitForStable(Path file) {
        try {
            long s1 = safeSize(file);
            Thread.sleep(250);
            long s2 = safeSize(file);
            if (s1 != s2) {
                Thread.sleep(350);
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private int pruneMissingDocuments(Path root, List<Path> files) {
        Path normalizedRoot = root.toAbsolutePath().normalize();
        Set<String> existing = new HashSet<>();
        for (Path file : files) {
            existing.add(file.toAbsolutePath().normalize().toString());
        }

        Map<UUID, String> stale = new HashMap<>();
        jdbcTemplate.query("SELECT id, source_path FROM kb_document", rs -> {
            String rawPath = rs.getString("source_path");
            if (!StringUtils.hasText(rawPath)) {
                return;
            }
            Path sourcePath;
            try {
                sourcePath = Path.of(rawPath).toAbsolutePath().normalize();
            } catch (Exception ignored) {
                return;
            }
            if (sourcePath.startsWith(normalizedRoot) && !existing.contains(sourcePath.toString())) {
                stale.put(UUID.fromString(rs.getString("id")), sourcePath.toString());
            }
        });

        for (UUID id : stale.keySet()) {
            deleteDocument(id);
        }
        return stale.size();
    }

    private long safeSize(Path file) {
        try {
            return Files.size(file);
        } catch (Exception ex) {
            return 0L;
        }
    }
}
