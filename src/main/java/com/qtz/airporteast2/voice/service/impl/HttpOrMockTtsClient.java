package com.qtz.airporteast2.voice.service.impl;

import com.qtz.airporteast2.voice.config.VoiceProperties;
import com.qtz.airporteast2.voice.service.TtsClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class HttpOrMockTtsClient implements TtsClient {

    private static final Logger log = LoggerFactory.getLogger(HttpOrMockTtsClient.class);

    private static final long HEALTH_CACHE_MS = 2000L;
    private static final Duration HEALTH_TIMEOUT = Duration.ofMillis(800);

    private final VoiceProperties voiceProperties;
    private final WebClient webClient;

    private final AtomicLong lastHealthCheckedAt = new AtomicLong(0L);
    private volatile boolean lastHealthOk = false;

    public HttpOrMockTtsClient(VoiceProperties voiceProperties, WebClient.Builder webClientBuilder) {
        this.voiceProperties = voiceProperties;
        this.webClient = webClientBuilder.build();
    }

    @Override
    public Flux<byte[]> synthesize(String text, String sessionId, long turnId) {
        if (!StringUtils.hasText(text)) {
            return Flux.empty();
        }

        if (!remoteEnabled()) {
            log.warn("TTS service is not configured. Skip audio synthesis. sessionId={}, turnId={}", sessionId, turnId);
            return Flux.empty();
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("text", text);
        body.put("sampleRate", voiceProperties.getAudioSampleRate());

        return webClient.post()
                .uri(normalizeUrl(voiceProperties.getTts().getBaseUrl(), voiceProperties.getTts().getStreamPath()))
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_OCTET_STREAM)
                .bodyValue(body)
                .retrieve()
                .bodyToFlux(org.springframework.core.io.buffer.DataBuffer.class)
                .map(dataBuffer -> {
                    byte[] bytes = new byte[dataBuffer.readableByteCount()];
                    dataBuffer.read(bytes);
                    DataBufferUtils.release(dataBuffer);
                    return bytes;
                })
                .timeout(Duration.ofMillis(voiceProperties.getTts().getTimeoutMs()))
                .onErrorResume(ex -> {
                    log.warn("TTS stream failed. Skip audio synthesis. sessionId={}, turnId={}, error={}",
                            sessionId, turnId, ex.getMessage());
                    return Flux.empty();
                });
    }

    @Override
    public boolean isAvailable() {
        if (!remoteEnabled()) {
            return false;
        }

        long now = System.currentTimeMillis();
        long last = lastHealthCheckedAt.get();
        if (now - last < HEALTH_CACHE_MS) {
            return lastHealthOk;
        }
        if (!lastHealthCheckedAt.compareAndSet(last, now)) {
            return lastHealthOk;
        }

        boolean ok;
        try {
            ok = Boolean.TRUE.equals(checkHealth().block(HEALTH_TIMEOUT.plusMillis(200)));
        } catch (Exception ignored) {
            ok = false;
        }

        lastHealthOk = ok;
        return ok;
    }

    private Mono<Boolean> checkHealth() {
        String healthUrl = normalizeUrl(voiceProperties.getTts().getBaseUrl(), "/health");

        return webClient.get()
                .uri(healthUrl)
                .accept(MediaType.APPLICATION_JSON)
                .exchangeToMono(resp -> {
                    int code = resp.statusCode().value();

                    // Backward compatibility: if TTS provider doesn't expose /health, treat it as "configured".
                    if (code == 404) {
                        return Mono.just(true);
                    }

                    if (!resp.statusCode().is2xxSuccessful()) {
                        return Mono.just(false);
                    }

                    return resp.bodyToMono(Map.class)
                            .map(m -> m != null && Boolean.TRUE.equals(m.get("ok")))
                            .defaultIfEmpty(true);
                })
                .timeout(HEALTH_TIMEOUT)
                .onErrorReturn(false);
    }

    private boolean remoteEnabled() {
        return StringUtils.hasText(voiceProperties.getTts().getBaseUrl());
    }

    private String normalizeUrl(String base, String path) {
        String cleanBase = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        String cleanPath = path.startsWith("/") ? path : "/" + path;
        return cleanBase + cleanPath;
    }
}