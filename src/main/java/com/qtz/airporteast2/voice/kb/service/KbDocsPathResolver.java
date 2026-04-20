package com.qtz.airporteast2.voice.kb.service;

import com.qtz.airporteast2.voice.config.VoiceProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

@Component
@ConditionalOnProperty(name = "voice.rag.mode", havingValue = "vector")
public class KbDocsPathResolver {

    private static final Logger log = LoggerFactory.getLogger(KbDocsPathResolver.class);

    private final VoiceProperties voiceProperties;
    private final AtomicReference<String> lastFallbackKey = new AtomicReference<>("");

    public KbDocsPathResolver(VoiceProperties voiceProperties) {
        this.voiceProperties = voiceProperties;
    }

    public Path resolveRoot() {
        Path fallback = Path.of("data", "docs").toAbsolutePath().normalize();
        String configured = voiceProperties.getRag().getDocsPath();
        if (!StringUtils.hasText(configured)) {
            return fallback;
        }

        Path configuredPath = Path.of(configured).toAbsolutePath().normalize();
        if (Files.exists(configuredPath)) {
            return configuredPath;
        }

        if (Files.exists(fallback) && !configuredPath.equals(fallback)) {
            warnFallback(configuredPath, fallback);
            return fallback;
        }
        return configuredPath;
    }

    private void warnFallback(Path configuredPath, Path fallback) {
        String key = configuredPath + "->" + fallback;
        String previous = lastFallbackKey.getAndSet(key);
        if (!key.equals(previous)) {
            log.warn("KB docs path not found, fallback to local docs. configured={}, fallback={}",
                    configuredPath,
                    fallback);
        }
    }
}
