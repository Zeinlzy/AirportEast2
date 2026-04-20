package com.qtz.airporteast2.voice.kb.service;

import com.qtz.airporteast2.voice.config.VoiceProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
@ConditionalOnProperty(name = "voice.rag.mode", havingValue = "vector")
public class KbDirectoryWatchService implements SmartLifecycle, Closeable {

    private static final Logger log = LoggerFactory.getLogger(KbDirectoryWatchService.class);

    private static final Set<String> ALLOWED_EXT = Set.of(
            "pdf", "doc", "docx", "txt", "md", "html", "htm", "xls", "xlsx", "ppt", "pptx");

    private final VoiceProperties voiceProperties;
    private final KbIngestionService ingestionService;
    private final KbDocsPathResolver docsPathResolver;

    private final ExecutorService watchThread = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "kb-watch");
        t.setDaemon(true);
        return t;
    });
    private final ExecutorService ingestThread = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "kb-ingest");
        t.setDaemon(true);
        return t;
    });
    private final ScheduledExecutorService debounceExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "kb-watch-debounce");
        t.setDaemon(true);
        return t;
    });

    private final Map<Path, ScheduledFuture<?>> pendingUpserts = new ConcurrentHashMap<>();
    private final Map<WatchKey, Path> keyToDir = new ConcurrentHashMap<>();
    private final AtomicBoolean overflowReindexPending = new AtomicBoolean(false);

    private volatile boolean running = false;
    private volatile WatchService watchService = null;

    public KbDirectoryWatchService(VoiceProperties voiceProperties,
                                   KbIngestionService ingestionService,
                                   KbDocsPathResolver docsPathResolver) {
        this.voiceProperties = voiceProperties;
        this.ingestionService = ingestionService;
        this.docsPathResolver = docsPathResolver;
    }

    @Override
    public void start() {
        if (running) {
            return;
        }
        if (!voiceProperties.getRag().isWatchEnabled()) {
            return;
        }

        Path root = docsPathResolver.resolveRoot();
        if (!Files.exists(root)) {
            log.warn("KB watch disabled: docs path not found: {}", root);
            return;
        }

        try {
            this.watchService = FileSystems.getDefault().newWatchService();
            registerAll(root);
            running = true;
            watchThread.submit(this::watchLoop);
            log.info("KB watch enabled: root={}, debounceMs={}",
                    root.toAbsolutePath(),
                    Math.max(200L, voiceProperties.getRag().getWatchDebounceMs()));

            if (voiceProperties.getRag().isWatchInitialIndex() && !voiceProperties.getRag().isAutoIndex()) {
                ingestThread.submit(() -> {
                    try {
                        log.info("KB initial index started...");
                        ingestionService.reindex(false);
                        log.info("KB initial index finished.");
                    } catch (Exception e) {
                        log.warn("KB initial index failed: {}", e.getMessage());
                    }
                });
            }
        } catch (Exception e) {
            log.warn("KB watch start failed: {}", e.getMessage());
            safeClose();
        }
    }

    @Override
    public void stop() {
        running = false;
        safeClose();
        debounceExecutor.shutdownNow();
        watchThread.shutdownNow();
        ingestThread.shutdownNow();
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }

    @Override
    public boolean isAutoStartup() {
        return true;
    }

    @Override
    public void stop(Runnable callback) {
        stop();
        callback.run();
    }

    @Override
    public void close() {
        stop();
    }

    private void watchLoop() {
        WatchService ws = this.watchService;
        if (ws == null) {
            return;
        }
        while (running) {
            WatchKey key;
            try {
                key = ws.take();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (ClosedWatchServiceException e) {
                return;
            }

            Path dir = keyToDir.get(key);
            if (dir != null) {
                for (WatchEvent<?> event : key.pollEvents()) {
                    handleEvent(dir, event);
                }
            }

            boolean valid = key.reset();
            if (!valid) {
                keyToDir.remove(key);
            }
        }
    }

    private void handleEvent(Path dir, WatchEvent<?> event) {
        if (event == null) {
            return;
        }
        WatchEvent.Kind<?> kind = event.kind();
        if (kind == StandardWatchEventKinds.OVERFLOW) {
            scheduleOverflowReindex();
            return;
        }

        Object ctx = event.context();
        if (!(ctx instanceof Path ctxPath)) {
            return;
        }
        Path fullPath = dir.resolve(ctxPath).toAbsolutePath();

        if (kind == StandardWatchEventKinds.ENTRY_CREATE) {
            if (Files.isDirectory(fullPath)) {
                registerAll(fullPath);
                scheduleDirectoryScan(fullPath);
                return;
            }
        }

        if (Files.isDirectory(fullPath)) {
            return;
        }

        if (!isAllowed(fullPath)) {
            return;
        }

        if (kind == StandardWatchEventKinds.ENTRY_DELETE) {
            cancelPending(fullPath);
            debounceExecutor.execute(() -> {
                try {
                    boolean deleted = ingestionService.deleteByPath(fullPath);
                    if (deleted) {
                        log.info("KB removed: {}", fullPath);
                    }
                } catch (Exception e) {
                    log.warn("KB remove failed: file={}, error={}", fullPath, e.getMessage());
                }
            });
            return;
        }

        scheduleUpsert(fullPath);
    }

    private void scheduleUpsert(Path file) {
        long debounceMs = Math.max(200L, voiceProperties.getRag().getWatchDebounceMs());
        ScheduledFuture<?> prev = pendingUpserts.put(file, debounceExecutor.schedule(() -> {
            pendingUpserts.remove(file);
            try {
                KbIngestionService.KbUpsertResult r = ingestionService.upsertFile(file, false);
                if (r.status() == KbIngestionService.UpsertStatus.INDEXED) {
                    log.info("KB indexed: file={}, chunks={}", file, r.chunks());
                } else if (r.status() == KbIngestionService.UpsertStatus.SKIPPED) {
                    log.info("KB skipped: file={}, reason={}", file, r.message());
                } else if (r.status() == KbIngestionService.UpsertStatus.FAILED) {
                    log.warn("KB index failed: file={}, reason={}", file, r.message());
                }
            } catch (Exception e) {
                log.warn("KB upsert failed: file={}, error={}", file, e.getMessage());
            }
        }, debounceMs, TimeUnit.MILLISECONDS));
        if (prev != null) {
            prev.cancel(false);
        }
    }

    private void cancelPending(Path file) {
        ScheduledFuture<?> prev = pendingUpserts.remove(file);
        if (prev != null) {
            prev.cancel(false);
        }
    }

    private void registerAll(Path root) {
        try {
            if (!Files.exists(root)) {
                return;
            }
            if (Files.isDirectory(root)) {
                registerDir(root);
                try (var stream = Files.walk(root)) {
                    stream.filter(Files::isDirectory).forEach(this::registerDir);
                }
            } else {
                registerDir(root.getParent());
            }
        } catch (Exception e) {
            log.debug("KB watch register failed: {}", e.getMessage());
        }
    }

    private void scheduleDirectoryScan(Path dir) {
        if (dir == null) {
            return;
        }
        ingestThread.submit(() -> {
            try (var stream = Files.walk(dir)) {
                stream.filter(Files::isRegularFile)
                        .filter(this::isAllowed)
                        .forEach(this::scheduleUpsert);
            } catch (Exception e) {
                log.warn("KB directory initial scan failed: dir={}, error={}", dir, e.getMessage());
            }
        });
    }

    private void scheduleOverflowReindex() {
        if (!overflowReindexPending.compareAndSet(false, true)) {
            return;
        }
        ingestThread.submit(() -> {
            try {
                log.warn("KB watch overflow detected, fallback to full reindex.");
                ingestionService.reindex(false);
            } catch (Exception e) {
                log.warn("KB overflow fallback reindex failed: {}", e.getMessage());
            } finally {
                overflowReindexPending.set(false);
            }
        });
    }

    private void registerDir(Path dir) {
        if (dir == null || watchService == null) {
            return;
        }
        try {
            WatchKey key = dir.register(
                    watchService,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY,
                    StandardWatchEventKinds.ENTRY_DELETE
            );
            keyToDir.put(key, dir);
        } catch (Exception ignored) {
        }
    }

    private boolean isAllowed(Path file) {
        String name = file.getFileName() == null ? "" : file.getFileName().toString();
        int idx = name.lastIndexOf('.');
        if (idx < 0) {
            return false;
        }
        String ext = name.substring(idx + 1).toLowerCase(java.util.Locale.ROOT);
        return ALLOWED_EXT.contains(ext);
    }

    private void safeClose() {
        WatchService ws = this.watchService;
        this.watchService = null;
        if (ws != null) {
            try {
                ws.close();
            } catch (IOException ignored) {
            }
        }
    }
}
