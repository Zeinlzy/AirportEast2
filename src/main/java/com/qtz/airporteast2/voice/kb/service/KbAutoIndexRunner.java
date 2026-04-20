package com.qtz.airporteast2.voice.kb.service;

import com.qtz.airporteast2.voice.config.VoiceProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "voice.rag.mode", havingValue = "vector")
public class KbAutoIndexRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(KbAutoIndexRunner.class);

    private final VoiceProperties voiceProperties;
    private final KbIngestionService ingestionService;

    public KbAutoIndexRunner(VoiceProperties voiceProperties, KbIngestionService ingestionService) {
        this.voiceProperties = voiceProperties;
        this.ingestionService = ingestionService;
    }

    @Override
    public void run(String... args) {
        if (!voiceProperties.getRag().isAutoIndex()) {
            return;
        }
        try {
            log.info("KB auto-index started...");
            ingestionService.reindex(false);
            log.info("KB auto-index finished.");
        } catch (Exception e) {
            log.warn("KB auto-index failed: {}", e.getMessage());
        }
    }
}

