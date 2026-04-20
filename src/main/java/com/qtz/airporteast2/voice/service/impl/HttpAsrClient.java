package com.qtz.airporteast2.voice.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.voice.config.VoiceProperties;
import com.qtz.airporteast2.voice.service.model.AsrStreamEvent;
import com.qtz.airporteast2.voice.service.AsrClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.client.ReactorNettyWebSocketClient;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class HttpAsrClient implements AsrClient {

    private static final Logger log = LoggerFactory.getLogger(HttpAsrClient.class);

    private final VoiceProperties voiceProperties;
    private final WebClient webClient;
    private final ObjectMapper objectMapper;

    private final ReactorNettyWebSocketClient webSocketClient = new ReactorNettyWebSocketClient();
    private final Map<String, StreamingSession> streamingSessions = new ConcurrentHashMap<>();

    public HttpAsrClient(VoiceProperties voiceProperties, WebClient.Builder webClientBuilder, ObjectMapper objectMapper) {
        this.voiceProperties = voiceProperties;
        this.webClient = webClientBuilder.build();
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<String> transcribePartial(byte[] audioPcm, String sessionId, long turnId) {
        return transcribe(audioPcm, sessionId, turnId, voiceProperties.getAsr().getPartialPath());
    }

    @Override
    public Mono<String> transcribeFinal(byte[] audioPcm, String sessionId, long turnId) {
        return transcribe(audioPcm, sessionId, turnId, voiceProperties.getAsr().getFinalPath());
    }

    private Mono<String> transcribe(byte[] audioPcm, String sessionId, long turnId, String path) {
        if (audioPcm == null || audioPcm.length == 0) {
            return Mono.just("");
        }

        if (!StringUtils.hasText(voiceProperties.getAsr().getBaseUrl())) {
            return Mono.just("");
        }

        String url = normalizeUrl(voiceProperties.getAsr().getBaseUrl(), path);
        return webClient.post()
                .uri(url)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header("X-Session-Id", sessionId)
                .header("X-Turn-Id", String.valueOf(turnId))
                .header("X-Sample-Rate", String.valueOf(voiceProperties.getAudioSampleRate()))
                .bodyValue(audioPcm)
                .retrieve()
                .bodyToMono(String.class)
                .map(this::extractText)
                .timeout(Duration.ofMillis(voiceProperties.getAsr().getTimeoutMs()))
                .onErrorResume(ex -> {
                    log.warn("ASR request failed. sessionId={}, turnId={}, url={}, error={}", sessionId, turnId, url, ex.getMessage());
                    return Mono.just("");
                });
    }

    @Override
    public boolean isAvailable() {
        return StringUtils.hasText(voiceProperties.getAsr().getBaseUrl()) || isStreamingEnabled();
    }

    private String normalizeUrl(String base, String path) {
        String cleanBase = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        String cleanPath = path.startsWith("/") ? path : "/" + path;

        if (cleanBase.endsWith("/api") && cleanPath.startsWith("/api/")) {
            cleanPath = cleanPath.substring(4);
        }
        return cleanBase + cleanPath;
    }

    private String extractText(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }

        String trimmed = raw.trim();
        if (!trimmed.startsWith("{")) {
            return trimmed;
        }

        try {
            JsonNode root = objectMapper.readTree(trimmed);
            if (root.hasNonNull("text")) {
                return root.get("text").asText("");
            }
            if (root.hasNonNull("result")) {
                return root.get("result").asText("");
            }
            if (root.hasNonNull("transcript")) {
                return root.get("transcript").asText("");
            }
            return "";
        } catch (Exception e) {
            return trimmed;
        }
    }

    @Override
    public boolean isStreamingEnabled() {
        return voiceProperties.getAsr().isStreamEnabled() && StringUtils.hasText(voiceProperties.getAsr().getStreamUrl());
    }

    @Override
    public Mono<Void> openStream(String sessionId) {
        if (!isStreamingEnabled() || !StringUtils.hasText(sessionId)) {
            return Mono.empty();
        }

        streamingSessions.computeIfAbsent(sessionId, StreamingSession::new).ensureStarted();

        return Mono.empty();
    }

    @Override
    public Mono<Void> closeStream(String sessionId) {
        StreamingSession ss = streamingSessions.remove(sessionId);
        if (ss != null) {
            ss.close();
        }
        return Mono.empty();
    }

    @Override
    public Mono<Void> resetStream(String sessionId) {
        if (!isStreamingEnabled()) {
            return Mono.empty();
        }
        StreamingSession ss = streamingSessions.computeIfAbsent(sessionId, StreamingSession::new);
        ss.ensureStarted();
        ss.clearPendingAudio();
        ss.sendText("{\"type\":\"reset\"}");
        return Mono.empty();
    }

    @Override
    public Mono<Void> sendAudioChunk(String sessionId, byte[] audioPcmChunk) {
        if (!isStreamingEnabled() || audioPcmChunk == null || audioPcmChunk.length == 0) {
            return Mono.empty();
        }

        StreamingSession ss = streamingSessions.computeIfAbsent(sessionId, StreamingSession::new);
        ss.ensureStarted();
        ss.sendBinary(audioPcmChunk);
        return Mono.empty();
    }

    @Override
    public Mono<String> finalizeStream(String sessionId, long turnId) {
        if (!isStreamingEnabled()) {
            return Mono.just("");
        }

        StreamingSession ss = streamingSessions.computeIfAbsent(sessionId, StreamingSession::new);
        ss.ensureStarted();

        return ss.finalizeTurn(turnId)
                .timeout(Duration.ofMillis(voiceProperties.getAsr().getStreamTimeoutMs()))
                .onErrorResume(ex -> {
                    log.warn("ASR WS finalize failed. sessionId={}, turnId={}, error={}", sessionId, turnId, ex.getMessage());
                    return Mono.just("");
                });
    }

    @Override
    public Flux<AsrStreamEvent> streamEvents(String sessionId) {
        if (!isStreamingEnabled() || !StringUtils.hasText(sessionId)) {
            return Flux.empty();
        }
        StreamingSession ss = streamingSessions.computeIfAbsent(sessionId, StreamingSession::new);
        return ss.eventFlux();
    }

    private final class StreamingSession {
        private final String sessionId;
        private final Object connectionLock = new Object();
        private final Object pendingAudioLock = new Object();
        private final ArrayDeque<byte[]> pendingAudio = new ArrayDeque<>();

        private final Sinks.Many<AsrStreamEvent> events = Sinks.many().multicast().onBackpressureBuffer();
        private final Map<Long, Sinks.One<String>> pendingFinals = new ConcurrentHashMap<>();
        private final AtomicBoolean connecting = new AtomicBoolean(false);

        private volatile Disposable connection;
        private volatile Sinks.Many<OutboundFrame> outbound;
        private volatile boolean ready = false;
        private volatile boolean closed = false;
        private volatile int pendingAudioBytes = 0;

        private StreamingSession(String sessionId) {
            this.sessionId = sessionId;
        }

        private Flux<AsrStreamEvent> eventFlux() {
            return Flux.defer(() -> ready
                    ? events.asFlux().startWith(AsrStreamEvent.ready(sessionId))
                    : events.asFlux());
        }

        private void ensureStarted() {
            if (closed || !isStreamingEnabled()) {
                return;
            }
            Disposable active = connection;
            if (active != null && !active.isDisposed()) {
                return;
            }
            if (!connecting.compareAndSet(false, true)) {
                return;
            }

            String url = voiceProperties.getAsr().getStreamUrl().trim();
            URI uri = URI.create(url);

            Sinks.Many<OutboundFrame> nextOutbound = Sinks.many().unicast().onBackpressureBuffer();
            outbound = nextOutbound;
            ready = false;
            sendText(String.format("{\"type\":\"config\",\"sampleRate\":%d}", voiceProperties.getAudioSampleRate()));

            Disposable newConnection = webSocketClient.execute(uri, wsSession -> {
                Mono<Void> sender = wsSession.send(nextOutbound.asFlux().map(frame -> frame.toWebSocketMessage(wsSession)));

                Mono<Void> receiver = wsSession.receive()
                        .filter(msg -> msg.getType() == WebSocketMessage.Type.TEXT)
                        .map(WebSocketMessage::getPayloadAsText)
                        .doOnNext(this::handleIncoming)
                        .doOnError(ex -> log.warn("ASR WS receive error. sessionId={}, err={}", sessionId, ex.getMessage()))
                        .then();

                return Mono.when(sender, receiver);
            })
            .doOnError(ex -> {
                log.warn("ASR WS connect failed. sessionId={}, url={}, err={}", sessionId, url, ex.getMessage());
                events.tryEmitNext(AsrStreamEvent.err(sessionId, null, ex.getMessage()));
            })
            .onErrorResume(ex -> Mono.empty())
            .doFinally(sig -> cleanupConnection(nextOutbound))
            .subscribe();
            connection = newConnection;
        }

        private void cleanupConnection(Sinks.Many<OutboundFrame> disconnectedOutbound) {
            pendingFinals.forEach((turnId, sink) -> sink.tryEmitValue(""));
            pendingFinals.clear();
            clearPendingAudio();

            synchronized (connectionLock) {
                if (outbound == disconnectedOutbound) {
                    ready = false;
                    outbound = null;
                    connection = null;
                    connecting.set(false);
                }
            }
        }

        private void close() {
            closed = true;
            clearPendingAudio();
            pendingFinals.forEach((turnId, sink) -> sink.tryEmitValue(""));
            pendingFinals.clear();
            try {
                Sinks.Many<OutboundFrame> out = outbound;
                if (out != null) {
                    out.tryEmitComplete();
                }
            } catch (Exception ignored) {
            }
            if (connection != null) {
                connection.dispose();
            }
            events.tryEmitComplete();
        }

        private void clearPendingAudio() {
            synchronized (pendingAudioLock) {
                pendingAudio.clear();
                pendingAudioBytes = 0;
            }
        }

        private void sendText(String text) {
            ensureStarted();
            Sinks.Many<OutboundFrame> out = outbound;
            if (out != null) {
                out.tryEmitNext(OutboundFrame.text(text));
            }
        }

        private void sendBinary(byte[] bytes) {
            ensureStarted();
            if (ready) {
                Sinks.Many<OutboundFrame> out = outbound;
                if (out != null) {
                    out.tryEmitNext(OutboundFrame.binary(bytes));
                }
                return;
            }

            synchronized (pendingAudioLock) {
                if (ready) {
                    Sinks.Many<OutboundFrame> out = outbound;
                    if (out != null) {
                        out.tryEmitNext(OutboundFrame.binary(bytes));
                    }
                    return;
                }
                pendingAudio.addLast(bytes);
                pendingAudioBytes += bytes.length;
                trimPendingAudioIfNeeded();
            }
        }

        private void trimPendingAudioIfNeeded() {
            int maxBytes = Math.max(voiceProperties.getAudioSampleRate() * 2, 16 * 1024);
            while (pendingAudioBytes > maxBytes && !pendingAudio.isEmpty()) {
                byte[] dropped = pendingAudio.removeFirst();
                pendingAudioBytes -= dropped.length;
            }
        }

        private void flushPendingAudio() {
            while (true) {
                byte[] chunk;
                synchronized (pendingAudioLock) {
                    chunk = pendingAudio.pollFirst();
                    if (chunk != null) {
                        pendingAudioBytes -= chunk.length;
                    }
                }
                if (chunk == null) {
                    return;
                }
                Sinks.Many<OutboundFrame> out = outbound;
                if (out != null) {
                    out.tryEmitNext(OutboundFrame.binary(chunk));
                }
            }
        }

        private Mono<String> finalizeTurn(long turnId) {
            ensureStarted();
            Sinks.One<String> sink = Sinks.one();
            pendingFinals.put(turnId, sink);
            flushPendingAudio();
            sendText(String.format("{\"type\":\"finalize\",\"turnId\":%d}", turnId));
            return sink.asMono().doFinally(sig -> pendingFinals.remove(turnId));
        }

        private void handleIncoming(String json) {
            if (!StringUtils.hasText(json)) {
                return;
            }

            try {
                JsonNode root = objectMapper.readTree(json);
                String type = root.path("type").asText("").trim().toLowerCase();
                if (!StringUtils.hasText(type)) {
                    return;
                }

                switch (type) {
                    case "ready" -> {
                        ready = true;
                        flushPendingAudio();
                        events.tryEmitNext(AsrStreamEvent.ready(sessionId));
                    }
                    case "partial" -> {
                        String text = root.path("text").asText("");
                        if (StringUtils.hasText(text)) {
                            events.tryEmitNext(AsrStreamEvent.partial(sessionId, text));
                        }
                    }
                    case "final" -> {
                        long turnId = root.path("turnId").asLong(0L);
                        String text = root.path("text").asText("");
                        events.tryEmitNext(AsrStreamEvent.fin(sessionId, turnId, text));
                        Sinks.One<String> sink = pendingFinals.remove(turnId);
                        if (sink != null) {
                            sink.tryEmitValue(text);
                        }
                    }
                    case "error" -> {
                        Long turnId = root.hasNonNull("turnId") ? root.get("turnId").asLong() : null;
                        String err = root.path("error").asText("error");
                        events.tryEmitNext(AsrStreamEvent.err(sessionId, turnId, err));
                        if (turnId != null) {
                            Sinks.One<String> sink = pendingFinals.remove(turnId);
                            if (sink != null) {
                                sink.tryEmitValue("");
                            }
                        }
                    }
                    default -> {
                    }
                }
            } catch (Exception e) {
            }
        }
    }

    private record OutboundFrame(String text, byte[] bytes) {

        static OutboundFrame text(String text) {
            return new OutboundFrame(text, null);
        }

        static OutboundFrame binary(byte[] bytes) {
            return new OutboundFrame(null, bytes);
        }

        WebSocketMessage toWebSocketMessage(org.springframework.web.reactive.socket.WebSocketSession session) {
            if (bytes != null) {
                return session.binaryMessage(factory -> factory.wrap(bytes));
            }
            return session.textMessage(text == null ? "" : text);
        }
    }
}
