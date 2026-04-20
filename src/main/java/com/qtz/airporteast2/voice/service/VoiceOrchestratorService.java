package com.qtz.airporteast2.voice.service;

import com.qtz.airporteast2.voice.config.VoiceProperties;
import com.qtz.airporteast2.voice.service.model.ClientControlMessage;
import com.qtz.airporteast2.voice.service.model.RagContext;
import com.qtz.airporteast2.voice.service.model.StructuredQueryResult;
import com.qtz.airporteast2.voice.service.model.VoicePipelineResult;
import com.qtz.airporteast2.voice.service.model.VoiceSessionState;
import com.qtz.airporteast2.voice.service.model.VoiceTextStreamChunk;
import com.qtz.airporteast2.voice.util.SentenceChunker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.WebSocketSession;
import reactor.core.Disposable;
import reactor.core.Disposables;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class VoiceOrchestratorService {

    private static final Logger log = LoggerFactory.getLogger(VoiceOrchestratorService.class);
    private static final Duration FAST_RAG_TIMEOUT = Duration.ofMillis(1800);
    private static final String REST_SESSION_ID = "rest";
    private static final long REST_TURN_ID = 0L;
    private static final String PHASE_PRIMARY = "primary";
    private static final String KB_MISS_REPLY = "知识库未检索到相关内容，请补充关键词或换个问法。";

    private final Map<String, VoiceSessionRuntime> sessionMap = new ConcurrentHashMap<>();

    private final VoiceProperties voiceProperties;
    private final AsrClient asrClient;
    private final RagService ragService;
    private final LlmClient llmClient;
    private final TtsClient ttsClient;
    private final VoiceQueryRoutingService voiceQueryRoutingService;
    private final StructuredDataQueryService structuredDataQueryService;
    private final VoiceSpeechTextFormatter voiceSpeechTextFormatter;
    private final VoiceSessionMessenger voiceSessionMessenger;
    private final VoiceActivityDetector voiceActivityDetector;
    private final SentenceChunker sentenceChunker = new SentenceChunker();

    @Autowired
    public VoiceOrchestratorService(VoiceProperties voiceProperties,
                                    AsrClient asrClient,
                                    RagService ragService,
                                    LlmClient llmClient,
                                    TtsClient ttsClient,
                                    VoiceQueryRoutingService voiceQueryRoutingService,
                                    StructuredDataQueryService structuredDataQueryService,
                                    VoiceSpeechTextFormatter voiceSpeechTextFormatter,
                                    VoiceSessionMessenger voiceSessionMessenger,
                                    VoiceActivityDetector voiceActivityDetector) {
        this.voiceProperties = voiceProperties;
        this.asrClient = asrClient;
        this.ragService = ragService;
        this.llmClient = llmClient;
        this.ttsClient = ttsClient;
        this.voiceQueryRoutingService = voiceQueryRoutingService;
        this.structuredDataQueryService = structuredDataQueryService;
        this.voiceSpeechTextFormatter = voiceSpeechTextFormatter;
        this.voiceSessionMessenger = voiceSessionMessenger;
        this.voiceActivityDetector = voiceActivityDetector;
    }

    VoiceOrchestratorService(VoiceProperties voiceProperties,
                             AsrClient asrClient,
                             RagService ragService,
                             LlmClient llmClient,
                             TtsClient ttsClient,
                             VoiceQueryRoutingService voiceQueryRoutingService,
                             com.fasterxml.jackson.databind.ObjectMapper objectMapper) {
        this(
                voiceProperties,
                asrClient,
                ragService,
                llmClient,
                ttsClient,
                voiceQueryRoutingService,
                StructuredDataQueryService.disabled(),
                new VoiceSpeechTextFormatter(),
                new VoiceSessionMessenger(objectMapper),
                new RmsVoiceActivityDetector(voiceProperties)
        );
    }

    VoiceOrchestratorService(VoiceProperties voiceProperties,
                             AsrClient asrClient,
                             RagService ragService,
                             LlmClient llmClient,
                             TtsClient ttsClient,
                             VoiceQueryRoutingService voiceQueryRoutingService,
                             StructuredDataQueryService structuredDataQueryService,
                             com.fasterxml.jackson.databind.ObjectMapper objectMapper) {
        this(
                voiceProperties,
                asrClient,
                ragService,
                llmClient,
                ttsClient,
                voiceQueryRoutingService,
                structuredDataQueryService,
                new VoiceSpeechTextFormatter(),
                new VoiceSessionMessenger(objectMapper),
                new RmsVoiceActivityDetector(voiceProperties)
        );
    }

    public void registerSession(WebSocketSession session) {
        VoiceSessionRuntime runtime = new VoiceSessionRuntime(session.getId(), session);
        sessionMap.put(session.getId(), runtime);
        llmClient.clearSession(session.getId());
        sendState(runtime, 0L, VoiceSessionState.LISTENING);

        if (asrClient.isStreamingEnabled()) {
            asrClient.openStream(runtime.getSessionId()).subscribe();
            runtime.setAsrEventDisposable(asrClient.streamEvents(runtime.getSessionId())
                    .filter(ev -> ev != null)
                    .doOnNext(ev -> {
                        if ("ready".equalsIgnoreCase(ev.type())) {
                            sendEvent(runtime, "session.ready", 0L, "connected",
                                    Map.of("sampleRate", voiceProperties.getAudioSampleRate()));
                            return;
                        }
                        if (!"partial".equalsIgnoreCase(ev.type()) || runtime.getState() != VoiceSessionState.LISTENING) {
                            return;
                        }
                        long turnId = runtime.currentTurnId() + 1;
                        sendEvent(runtime, "asr.partial", turnId, ev.text(), Collections.emptyMap());
                    })
                    .subscribe());
            return;
        }

        sendEvent(runtime, "session.ready", 0L, "connected",
                Map.of("sampleRate", voiceProperties.getAudioSampleRate()));
    }

    public void removeSession(String sessionId) {
        VoiceSessionRuntime runtime = sessionMap.remove(sessionId);
        if (runtime != null) {
            runtime.cancelAssistant();
            runtime.disposeAsrEventDisposable();
            runtime.resetAudio();
            runtime.resetVadState();
            voiceActivityDetector.reset();
        }
        llmClient.clearSession(sessionId);
        asrClient.closeStream(sessionId).subscribe();
    }

    public void handleAudioFrame(String sessionId, byte[] audioBytes) {
        VoiceSessionRuntime runtime = sessionMap.get(sessionId);
        if (runtime == null || audioBytes == null || audioBytes.length == 0) {
            return;
        }

        long now = System.currentTimeMillis();
        if (shouldDiscardIncomingAudio(runtime, now)) {
            return;
        }

        if (runtime.getState() != VoiceSessionState.LISTENING) {
            if (!isVoiceFrame(audioBytes)) {
                return;
            }
            interruptAssistant(runtime, "barge_in");
        }

        boolean voiceFrame = isVoiceFrame(audioBytes);
        boolean speechWasDetected = runtime.isSpeechDetected();
        if (!speechWasDetected) {
            runtime.bufferPreSpeechAudio(audioBytes, preSpeechBufferBytes());
            if (!runtime.confirmSpeechStart(audioBytes, voiceFrame, speechStartConfirmBytes())) {
                return;
            }

            byte[] bufferedAudio = runtime.consumePreSpeechAudio();
            appendAudioAndStream(runtime, bufferedAudio);
            runtime.markVoiceFrame(now);
            sendEvent(runtime, "vad.speech_start", runtime.currentTurnId() + 1,
                    "speech_started", Collections.emptyMap());
        } else {
            appendAudioAndStream(runtime, audioBytes);
            if (voiceFrame) {
                runtime.markVoiceFrame(now);
            }
        }

        if (runtime.isSpeechDetected() && !asrClient.isStreamingEnabled()) {
            emitAsrPartial(runtime);
        }

        if (shouldAutoFinalize(runtime, now)) {
            sendEvent(runtime, "vad.endpoint", runtime.currentTurnId() + 1, "speech_end_detected", Map.of(
                    "speechMs", runtime.speechDurationMs(now),
                    "silenceMs", runtime.silenceDurationMs(now)
            ));
            processAudioTurn(runtime, null);
        }
    }

    public void handleControl(String sessionId, ClientControlMessage message) {
        VoiceSessionRuntime runtime = sessionMap.get(sessionId);
        if (runtime == null || message == null) {
            return;
        }

        if (message.getEnableRag() != null) {
            runtime.setRagEnabled(Boolean.TRUE.equals(message.getEnableRag()));
        }

        String type = StringUtils.hasText(message.getType()) ? message.getType().trim().toLowerCase() : "";
        switch (type) {
            case "start", "listen", "session.start" -> {
                runtime.resetAudio();
                runtime.resetVadState();
                voiceActivityDetector.reset();
                runtime.clearLastStructuredQueryContext();
                asrClient.resetStream(sessionId).subscribe();
                interruptAssistant(runtime, "session.start");
                llmClient.clearSession(sessionId);
                runtime.setState(VoiceSessionState.LISTENING);
                sendState(runtime, runtime.currentTurnId(), VoiceSessionState.LISTENING);
            }
            case "stop", "end", "user.stop" -> {
                interruptAssistant(runtime, "user.stop");
                processAudioTurn(runtime, message.getText());
            }
            case "text", "user.text" -> {
                interruptAssistant(runtime, "user.text");
                processTextTurn(runtime, message.getText());
            }
            case "interrupt" -> {
                InterruptOutcome outcome = interruptAssistant(runtime, "user.interrupt");
                runtime.resetAudio();
                runtime.resetVadState();
                voiceActivityDetector.reset();
                asrClient.resetStream(sessionId).subscribe();
                runtime.setState(VoiceSessionState.LISTENING);
                if (outcome.turnId() > 0 && !outcome.sessionInterruptedEmitted()) {
                    sendEvent(runtime, "session.interrupted", outcome.turnId(), "interrupt", Map.of("reason", "user.interrupt"));
                }
                if (outcome.turnId() > 0 && !outcome.ttsInterruptedEmitted()) {
                    sendEvent(runtime, "tts.interrupt", outcome.turnId(), "interrupt", Map.of("reason", "user.interrupt"));
                }
                sendState(runtime, runtime.currentTurnId(), VoiceSessionState.LISTENING);
            }
            case "ping" -> sendEvent(runtime, "pong", runtime.currentTurnId(), "pong", Collections.emptyMap());
            default -> {
                if (StringUtils.hasText(message.getText())) {
                    processTextTurn(runtime, message.getText());
                } else {
                    sendEvent(runtime, "warn", runtime.currentTurnId(), "unknown control type", Map.of("type", type));
                }
            }
        }
    }

    public Mono<VoicePipelineResult> runPipeline(byte[] audioBytes, String text, boolean enableRag) {
        return runPipeline(audioBytes, text, enableRag, true);
    }

    public Mono<VoicePipelineResult> runPipeline(byte[] audioBytes, String text, boolean enableRag, boolean includeAudio) {
        long startAt = System.currentTimeMillis();
        Mono<String> userTextMono = StringUtils.hasText(text)
                ? Mono.just(text.trim())
                : asrClient.transcribeFinal(audioBytes == null ? new byte[0] : audioBytes, REST_SESSION_ID, REST_TURN_ID)
                .map(String::trim)
                .defaultIfEmpty("test voice input");

        return userTextMono.flatMap(userText -> resolveStructuredQuery(userText, null)
                .flatMap(structuredResult -> {
                    if (structuredResult.isTerminal()) {
                        return toStructuredPipelineResult(startAt, userText, structuredResult, includeAudio);
                    }
                    Mono<RagContext> ragMono = resolveRagContext(userText, enableRag, true);
                    return ragMono.flatMap(ragContext -> buildReplyMono(REST_SESSION_ID, REST_TURN_ID, userText, ragContext)
                            .flatMap(reply -> toPipelineResult(startAt, userText, ragContext, reply, includeAudio)));
                }));
    }

    public Flux<VoiceTextStreamChunk> streamTextPipeline(String text, boolean enableRag) {
        long startAt = System.currentTimeMillis();
        Mono<String> userTextMono = StringUtils.hasText(text) ? Mono.just(text.trim()) : Mono.just("");

        return userTextMono.flatMapMany(userText -> {
            if (!StringUtils.hasText(userText)) {
                return Flux.just(VoiceTextStreamChunk.error("empty message"));
            }

            return resolveStructuredQuery(userText, null)
                    .flatMapMany(structuredResult -> {
                        if (structuredResult.isTerminal()) {
                            return splitToTokens(structuredResult.answer())
                                    .map(VoiceTextStreamChunk::token)
                                    .concatWith(Mono.fromSupplier(() -> VoiceTextStreamChunk.done(
                                            structuredResult.references(),
                                            System.currentTimeMillis() - startAt
                                    )));
                        }

                        Mono<RagContext> ragMono = resolveRagContext(userText, enableRag, true);
                        return ragMono.flatMapMany(ragContext -> llmClient.streamReplyFast(userText, ragContext, REST_SESSION_ID, REST_TURN_ID)
                                .filter(StringUtils::hasText)
                                .map(VoiceTextStreamChunk::token)
                                .concatWith(Mono.fromSupplier(() -> VoiceTextStreamChunk.done(
                                        ragContext.references(),
                                        System.currentTimeMillis() - startAt
                                ))));
                    });
        }).onErrorResume(ex -> {
            log.warn("Text stream failed. error={}", ex.getMessage());
            return Flux.just(VoiceTextStreamChunk.error(ex.getMessage()));
        });
    }

    public Map<String, Object> serviceStatus() {
        return Map.of(
                "asrAvailable", asrClient.isAvailable(),
                "ragAvailable", ragService.isAvailable(),
                "llmAvailable", llmClient.isAvailable(),
                "ttsAvailable", ttsClient.isAvailable(),
                "vadEnabled", voiceProperties.getVad().isEnabled()
        );
    }

    private Mono<VoicePipelineResult> toPipelineResult(long startAt,
                                                       String userText,
                                                       RagContext ragContext,
                                                       String reply,
                                                       boolean includeAudio) {
        String cleanedReply = sanitizeForSpeech(reply);
        String outputReply = StringUtils.hasText(cleanedReply) ? cleanedReply : reply;
        if (!includeAudio) {
            return Mono.just(new VoicePipelineResult(
                    userText,
                    outputReply,
                    ragContext.references(),
                    new byte[0],
                    System.currentTimeMillis() - startAt
            ));
        }

        String ttsText = normalizeForTts(outputReply);
        return ttsClient.synthesize(ttsText, REST_SESSION_ID, REST_TURN_ID)
                .reduce(new ByteArrayOutputStream(), (out, chunk) -> {
                    try {
                        out.write(chunk);
                        return out;
                    } catch (IOException e) {
                        throw new IllegalStateException("Merge audio chunk failed", e);
                    }
                })
                .map(out -> new VoicePipelineResult(
                        userText,
                        outputReply,
                        ragContext.references(),
                        out.toByteArray(),
                        System.currentTimeMillis() - startAt
                ));
    }

    private Mono<VoicePipelineResult> toStructuredPipelineResult(long startAt,
                                                                String userText,
                                                                StructuredQueryResult structuredResult,
                                                                boolean includeAudio) {
        String reply = StringUtils.hasText(structuredResult.answer()) ? structuredResult.answer() : "";
        String cleanedReply = sanitizeForSpeech(reply);
        String outputReply = StringUtils.hasText(cleanedReply) ? cleanedReply : reply;
        if (!includeAudio) {
            return Mono.just(new VoicePipelineResult(
                    userText,
                    outputReply,
                    structuredResult.references(),
                    new byte[0],
                    System.currentTimeMillis() - startAt
            ));
        }

        String speechText = StringUtils.hasText(structuredResult.speechAnswer()) ? structuredResult.speechAnswer() : outputReply;
        return ttsClient.synthesize(normalizeForTts(speechText), REST_SESSION_ID, REST_TURN_ID)
                .reduce(new ByteArrayOutputStream(), (out, chunk) -> {
                    try {
                        out.write(chunk);
                        return out;
                    } catch (IOException e) {
                        throw new IllegalStateException("Merge audio chunk failed", e);
                    }
                })
                .map(out -> new VoicePipelineResult(
                        userText,
                        outputReply,
                        structuredResult.references(),
                        out.toByteArray(),
                        System.currentTimeMillis() - startAt
                ));
    }

    private void emitAsrPartial(VoiceSessionRuntime runtime) {
        long now = System.currentTimeMillis();
        if (now - runtime.getLastPartialAt() < voiceProperties.getPartialIntervalMs()) {
            return;
        }
        if (!runtime.getPartialInFlight().compareAndSet(false, true)) {
            return;
        }
        runtime.setLastPartialAt(now);

        long turnId = runtime.currentTurnId() + 1;
        byte[] snapshot = runtime.snapshotAudio();
        asrClient.transcribePartial(snapshot, runtime.getSessionId(), turnId)
                .filter(StringUtils::hasText)
                .doOnNext(text -> sendEvent(runtime, "asr.partial", turnId, text, Collections.emptyMap()))
                .doFinally(signalType -> runtime.getPartialInFlight().set(false))
                .subscribe(
                        ignored -> {
                        },
                        ex -> log.debug("ASR partial failed. sessionId={}, err={}", runtime.getSessionId(), ex.getMessage())
                );
    }

    private boolean shouldAutoFinalize(VoiceSessionRuntime runtime, long now) {
        if (!voiceProperties.getVad().isEnabled()) {
            return false;
        }
        if (!runtime.isSpeechDetected()) {
            return false;
        }
        if (runtime.audioSize() < voiceProperties.getVad().getMinFinalAudioBytes()) {
            return false;
        }
        if (runtime.speechDurationMs(now) < voiceProperties.getVad().getMinSpeechMs()) {
            return false;
        }
        return runtime.silenceDurationMs(now) >= voiceProperties.getVad().getSilenceMs();
    }

    private boolean isVoiceFrame(byte[] pcmBytes) {
        return voiceActivityDetector.isSpeech(pcmBytes);
    }

    private boolean shouldDiscardIncomingAudio(VoiceSessionRuntime runtime, long now) {
        if (!voiceProperties.isDiscardAudioDuringSpeaking()) {
            return false;
        }
        return runtime.shouldDiscardAudio(now) || runtime.getState() == VoiceSessionState.SPEAKING;
    }

    private void appendAudioAndStream(VoiceSessionRuntime runtime, byte[] audioBytes) {
        if (audioBytes == null || audioBytes.length == 0) {
            return;
        }
        runtime.appendAudio(audioBytes, voiceProperties.getMaxAudioBytes());
        if (asrClient.isStreamingEnabled()) {
            asrClient.sendAudioChunk(runtime.getSessionId(), audioBytes).subscribe();
        }
    }

    private int preSpeechBufferBytes() {
        long bufferMs = Math.max(0L, voiceProperties.getVad().getPreSpeechBufferMs());
        long bytes = bufferMs * Math.max(1, voiceProperties.getAudioSampleRate()) * 2L / 1000L;
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, bytes));
    }

    private int speechStartConfirmBytes() {
        long confirmMs = Math.max(0L, voiceProperties.getVad().getSpeechStartConfirmMs());
        long bytes = confirmMs * Math.max(1, voiceProperties.getAudioSampleRate()) * 2L / 1000L;
        return (int) Math.max(1L, Math.min(Integer.MAX_VALUE, bytes));
    }

    private void processAudioTurn(VoiceSessionRuntime runtime, String directText) {
        if (!runtime.compareAndSetState(VoiceSessionState.LISTENING, VoiceSessionState.THINKING)) {
            return;
        }

        long turnId = runtime.nextTurnId();
        sendState(runtime, turnId, VoiceSessionState.THINKING);
        VoiceAssistantTurnTracker tracker = runtime.beginAssistantTurn(turnId, System.currentTimeMillis());

        byte[] audio = runtime.drainAudio();
        runtime.resetVadState();
        voiceActivityDetector.reset();

        if (!StringUtils.hasText(directText) && audio.length < voiceProperties.getVad().getMinFinalAudioBytes()) {
            sendEvent(runtime, "warn", turnId, "audio too short", Collections.emptyMap());
            runtime.setState(VoiceSessionState.LISTENING);
            sendState(runtime, turnId, VoiceSessionState.LISTENING);
            runtime.clearActiveTurnTracker(tracker);
            return;
        }

        Mono<String> userTextMono = StringUtils.hasText(directText)
                ? Mono.just(directText.trim())
                : transcribeTurn(runtime, turnId, audio);

        Disposable.Composite turnComposite = Disposables.composite();
        runtime.setAssistantDisposable(turnComposite);
        Disposable root = userTextMono
                .flatMapMany(userText -> {
                    String finalUserText = userText == null ? "" : userText.trim();
                    if (!StringUtils.hasText(finalUserText)) {
                        sendEvent(runtime, "asr.empty", turnId, "ASR returned empty text", Collections.emptyMap());
                        return Flux.empty();
                    }

                    sendEvent(runtime, "asr.final", turnId, finalUserText, Collections.emptyMap());
                    long structuredStartedAt = System.currentTimeMillis();
                    return resolveStructuredQuery(finalUserText, runtime)
                            .doOnNext(ignored -> tracker.setStructuredMs(System.currentTimeMillis() - structuredStartedAt))
                            .flatMapMany(structuredResult -> {
                                if (structuredResult.status() == StructuredQueryResult.Status.FALLBACK) {
                                    sendStructuredResult(runtime, turnId, structuredResult);
                                }
                                if (structuredResult.isTerminal()) {
                                    if (structuredResult.nextContext() != null) {
                                        runtime.setLastStructuredQueryContext(structuredResult.nextContext());
                                    }
                                    runtime.setState(VoiceSessionState.SPEAKING);
                                    runtime.setSpeakingTurnId(turnId);
                                    sendState(runtime, turnId, VoiceSessionState.SPEAKING);
                                    tracker.markPrimaryStarted(System.currentTimeMillis());
                                    tracker.setRagRoute("skip");
                                    return streamStructuredAudio(runtime, turnId, structuredResult, PHASE_PRIMARY, tracker);
                                }

                                return streamTwoStageAssistantAudio(runtime, turnId, finalUserText, tracker, turnComposite);
                            });
                })
                .onErrorResume(ex -> {
                    log.warn("Voice turn failed. sessionId={}, turnId={}, error={}",
                            runtime.getSessionId(), turnId, ex.getMessage());
                    sendEvent(runtime, "error", turnId, ex.getMessage(), Collections.emptyMap());
                    return Flux.empty();
                })
                .doFinally(signalType -> {
                    runtime.clearAssistantDisposable(turnComposite);
                    finishAssistantTurn(runtime, turnId, tracker);
                })
                .subscribe(
                        ignored -> {
                        },
                        ex -> log.debug("Voice turn reactive error consumed. sessionId={}, turnId={}, error={}",
                                runtime.getSessionId(), turnId, ex.getMessage())
                );
        turnComposite.add(root);
        if (turnComposite.isDisposed()) {
            runtime.clearAssistantDisposable(turnComposite);
        }
    }

    private Mono<String> transcribeTurn(VoiceSessionRuntime runtime, long turnId, byte[] audio) {
        if (!asrClient.isStreamingEnabled()) {
            return asrClient.transcribeFinal(audio, runtime.getSessionId(), turnId).map(String::trim);
        }

        return asrClient.finalizeStream(runtime.getSessionId(), turnId)
                .map(String::trim)
                .flatMap(text -> StringUtils.hasText(text)
                        ? Mono.just(text)
                        : asrClient.transcribeFinal(audio, runtime.getSessionId(), turnId).map(String::trim));
    }

    private void processTextTurn(VoiceSessionRuntime runtime, String text) {
        runtime.resetAudio();
        runtime.resetVadState();
        voiceActivityDetector.reset();
        processAudioTurn(runtime, text);
    }

    private Flux<byte[]> streamTwoStageAssistantAudio(VoiceSessionRuntime runtime,
                                                      long turnId,
                                                      String userText,
                                                      VoiceAssistantTurnTracker tracker,
                                                      Disposable.Composite turnComposite) {
        runtime.setState(VoiceSessionState.SPEAKING);
        runtime.setSpeakingTurnId(turnId);
        sendState(runtime, turnId, VoiceSessionState.SPEAKING);

        Sinks.One<RagStageResult> ragSink = Sinks.one();
        turnComposite.add(startRagResolution(runtime, turnId, userText, tracker, ragSink));

        return Mono.defer(ragSink::asMono)
                .flatMapMany(ragStageResult -> streamTokenAudio(
                        runtime,
                        turnId,
                        buildRealtimeReplyStream(runtime, turnId, userText, ragStageResult),
                        PHASE_PRIMARY,
                        tracker,
                        () -> tracker.markPrimaryStarted(System.currentTimeMillis())
                ))
                .doOnComplete(tracker::markPrimaryCompleted);
    }

    private Flux<byte[]> streamTokenAudio(VoiceSessionRuntime runtime,
                                          long turnId,
                                          Flux<String> source,
                                          String phase,
                                          VoiceAssistantTurnTracker tracker,
                                          Runnable onLlmStart) {
        Runnable startHook = onLlmStart == null ? () -> {
        } : onLlmStart;
        StringBuilder fullReply = new StringBuilder();
        Flux<String> tokenFlux = (source == null ? Flux.<String>empty() : source)
                .filter(StringUtils::hasText)
                .doOnSubscribe(sub -> {
                    sendEvent(runtime, "llm.start", turnId, "", phaseMeta(phase, Collections.emptyMap()));
                    startHook.run();
                })
                .doOnNext(token -> {
                    fullReply.append(token);
                    if (PHASE_PRIMARY.equals(phase)) {
                        tracker.markPrimaryFirstToken(System.currentTimeMillis());
                    }
                    sendEvent(runtime, "llm.token", turnId, token, phaseMeta(phase, Collections.emptyMap()));
                })
                .doOnComplete(() -> {
                    String rawReply = fullReply.toString();
                    String cleanedReply = sanitizeForSpeech(rawReply);
                    String outputReply = StringUtils.hasText(cleanedReply) ? cleanedReply : rawReply;
                    sendEvent(runtime, "llm.end", turnId, outputReply, phaseMeta(phase, Collections.emptyMap()));
                    sendEvent(runtime, "assistant.text", turnId, outputReply, phaseMeta(phase, Collections.emptyMap()));
                });

        return sentenceChunker.chunk(tokenFlux)
                .map(this::sanitizeForSpeech)
                .filter(StringUtils::hasText)
                .doOnSubscribe(sub -> sendEvent(runtime, "tts.start", turnId, "", ttsStreamMeta(phase)))
                .concatMap(sentence -> synthesizeRealtimeAudio(sentence, runtime.getSessionId(), turnId))
                .doOnNext(audioChunk -> {
                    if (PHASE_PRIMARY.equals(phase)) {
                        tracker.markPrimaryFirstAudio(System.currentTimeMillis());
                    }
                    sendAudio(runtime, turnId, audioChunk);
                })
                .doOnComplete(() -> sendEvent(runtime, "tts.end", turnId, "", phaseMeta(phase, Collections.emptyMap())));
    }

    private Flux<byte[]> streamStructuredAudio(VoiceSessionRuntime runtime,
                                               long turnId,
                                               StructuredQueryResult structuredResult,
                                               String phase,
                                               VoiceAssistantTurnTracker tracker) {
        sendStructuredResult(runtime, turnId, structuredResult);

        String answer = StringUtils.hasText(structuredResult.answer()) ? structuredResult.answer() : "";
        String cleanedAnswer = sanitizeForSpeech(answer);
        String outputAnswer = StringUtils.hasText(cleanedAnswer) ? cleanedAnswer : answer;
        String speechAnswer = StringUtils.hasText(structuredResult.speechAnswer()) ? structuredResult.speechAnswer() : outputAnswer;
        sendEvent(runtime, "assistant.text", turnId, outputAnswer, phaseMeta(phase, Collections.emptyMap()));

        return sentenceChunker.chunk(splitToTokens(speechAnswer))
                .map(this::sanitizeForSpeech)
                .filter(StringUtils::hasText)
                .doOnSubscribe(sub -> sendEvent(runtime, "tts.start", turnId, "", ttsStreamMeta(phase)))
                .concatMap(sentence -> synthesizeRealtimeAudio(sentence, runtime.getSessionId(), turnId))
                .doOnNext(audioChunk -> {
                    if (PHASE_PRIMARY.equals(phase)) {
                        tracker.markPrimaryFirstAudio(System.currentTimeMillis());
                    }
                    sendAudio(runtime, turnId, audioChunk);
                })
                .doOnComplete(() -> sendEvent(runtime, "tts.end", turnId, "", phaseMeta(phase, Collections.emptyMap())));
    }

    private InterruptOutcome interruptAssistant(VoiceSessionRuntime runtime, String reason) {
        if (runtime == null) {
            return InterruptOutcome.none();
        }

        long speakingTurnId = runtime.getSpeakingTurnId();
        long activeTurnId = speakingTurnId > 0 ? speakingTurnId : runtime.currentTurnId();
        boolean hadActiveAssistant = speakingTurnId > 0 || runtime.getState() != VoiceSessionState.LISTENING;
        boolean ttsInterruptedEmitted = false;
        boolean sessionInterruptedEmitted = false;

        runtime.cancelAssistant();
        if (speakingTurnId > 0) {
            runtime.clearSpeakingTurnId(speakingTurnId);
            markAudioDiscardCooldown(runtime);
            sendEvent(runtime, "tts.interrupt", speakingTurnId, "interrupt", Map.of("reason", reason));
            ttsInterruptedEmitted = true;
        }
        if (hadActiveAssistant && activeTurnId > 0) {
            sendEvent(runtime, "session.interrupted", activeTurnId, "interrupt", Map.of("reason", reason));
            sessionInterruptedEmitted = true;
        }

        if (runtime.getState() != VoiceSessionState.LISTENING) {
            runtime.resetAudio();
            runtime.resetVadState();
            voiceActivityDetector.reset();
            asrClient.resetStream(runtime.getSessionId()).subscribe();
            runtime.setState(VoiceSessionState.LISTENING);
            sendState(runtime, runtime.currentTurnId(), VoiceSessionState.LISTENING);
        }
        return new InterruptOutcome(activeTurnId, ttsInterruptedEmitted, sessionInterruptedEmitted);
    }

    private void markAudioDiscardCooldown(VoiceSessionRuntime runtime) {
        if (!voiceProperties.isDiscardAudioDuringSpeaking()) {
            return;
        }
        long delayMs = Math.max(0L, voiceProperties.getResumeListeningDelayMs());
        runtime.discardAudioUntil(System.currentTimeMillis() + delayMs);
    }

    private Flux<byte[]> synthesizeRealtimeAudio(String sentence, String sessionId, long turnId) {
        return ttsClient.synthesize(normalizeForTts(sentence), sessionId, turnId)
                .filter(bytes -> bytes != null && bytes.length > 0);
    }

    private Map<String, Object> ttsStreamMeta(String phase) {
        return phaseMeta(phase, Map.of(
                "audioFormat", "pcm_s16le",
                "sampleRate", voiceProperties.getAudioSampleRate(),
                "channels", 1,
                "bitsPerSample", 16
        ));
    }

    private Disposable startRagResolution(VoiceSessionRuntime runtime,
                                          long turnId,
                                          String userText,
                                          VoiceAssistantTurnTracker tracker,
                                          Sinks.One<RagStageResult> ragSink) {
        long ragStartedAt = System.currentTimeMillis();
        VoiceQueryRoutingService.RagRoute route = resolveRealtimeRagRoute(userText, runtime.isRagEnabled());
        tracker.setRagRoute(route.name().toLowerCase(Locale.ROOT));
        return resolveRagContext(userText, runtime.isRagEnabled(), route)
                .defaultIfEmpty(RagContext.empty())
                .subscribe(
                        ragContext -> {
                            long ragMs = System.currentTimeMillis() - ragStartedAt;
                            boolean deferred = route != VoiceQueryRoutingService.RagRoute.SKIP && tracker.hasPrimaryStarted();
                            tracker.setRagMs(ragMs);
                            tracker.setRagDeferred(deferred);
                            tracker.markRagCompleted();

                            Map<String, Object> meta = new LinkedHashMap<>();
                            meta.put("references", ragContext.references());
                            meta.put("strategy", resolveStrategy(ragContext));
                            meta.put("route", route.name().toLowerCase(Locale.ROOT));
                            meta.put("deferred", deferred);
                            sendEvent(runtime, "rag.result", turnId, ragContext.hit() ? "hit" : "miss", meta);
                            if (deferred) {
                                sendEvent(runtime, "rag.deferred", turnId, "deferred", Map.of(
                                        "route", route.name().toLowerCase(Locale.ROOT),
                                        "hit", ragContext.hit()
                                ));
                            }
                            ragSink.tryEmitValue(new RagStageResult(route, ragContext));
                        },
                        ex -> {
                            tracker.setRagMs(System.currentTimeMillis() - ragStartedAt);
                            tracker.markRagCompleted();
                            ragSink.tryEmitValue(new RagStageResult(route, RagContext.empty()));
                        }
                );
    }

    private Flux<String> buildRealtimeReplyStream(VoiceSessionRuntime runtime,
                                                  long turnId,
                                                  String userText,
                                                  RagStageResult ragStageResult) {
        RagContext ragContext = ragStageResult == null || ragStageResult.ragContext() == null
                ? RagContext.empty()
                : ragStageResult.ragContext();
        if (isKbOnlyPolicy()) {
            if (!ragContext.hit()) {
                return Flux.just(KB_MISS_REPLY);
            }
            String kbDraft = composeKbDraft(ragContext);
            return llmClient.streamKbOnlyReplyFast(userText, kbDraft, runtime.getSessionId(), turnId);
        }
        return llmClient.streamReplyFast(userText, ragContext, runtime.getSessionId(), turnId);
    }

    private Mono<String> buildReplyMono(String sessionId, long turnId, String userText, RagContext ragContext) {
        if (isKbOnlyPolicy()) {
            if (ragContext == null || !ragContext.hit()) {
                return Mono.just(KB_MISS_REPLY);
            }
            String kbDraft = composeKbDraft(ragContext);
            return llmClient.streamKbOnlyReply(userText, kbDraft, sessionId, turnId)
                    .collectList()
                    .map(tokens -> String.join("", tokens));
        }

        return llmClient.streamReply(userText, ragContext, sessionId, turnId)
                .collectList()
                .map(tokens -> String.join("", tokens));
    }

    private String resolveStrategy(RagContext ragContext) {
        if (isKbOnlyPolicy()) {
            return ragContext != null && ragContext.hit() ? "kb_polish" : "kb_miss";
        }
        return "llm";
    }

    private boolean isKbOnlyPolicy() {
        String policy = voiceProperties.getRag() == null ? "" : voiceProperties.getRag().getAnswerPolicy();
        return "kb_only".equalsIgnoreCase(policy);
    }

    private String composeKbDraft(RagContext ragContext) {
        if (ragContext == null || ragContext.references() == null || ragContext.references().isEmpty()) {
            return "";
        }

        final int maxChars = 400;
        StringBuilder out = new StringBuilder();
        for (String ref : ragContext.references()) {
            if (!StringUtils.hasText(ref)) {
                continue;
            }

            String cleaned = ref.trim();
            if (!StringUtils.hasText(cleaned)) {
                continue;
            }
            if (out.length() >= maxChars) {
                break;
            }
            if (out.length() > 0) {
                out.append('\n');
            }

            int remaining = maxChars - out.length();
            if (cleaned.length() > remaining) {
                out.append(cleaned, 0, Math.max(0, remaining));
                break;
            }
            out.append(cleaned);
        }
        return out.toString().trim();
    }

    private Flux<String> splitToTokens(String text) {
        if (!StringUtils.hasText(text)) {
            return Flux.empty();
        }
        return Flux.fromIterable(text.chars().mapToObj(c -> String.valueOf((char) c)).toList());
    }

    private Mono<RagContext> resolveRagContext(String userText, boolean enableRag, boolean preferFastDefault) {
        if (!enableRag || !StringUtils.hasText(userText)) {
            return Mono.just(RagContext.empty());
        }

        VoiceQueryRoutingService.RagRoute route = voiceQueryRoutingService.decideRoute(userText, preferFastDefault);
        return resolveRagContext(userText, enableRag, route);
    }

    private Mono<RagContext> resolveRagContext(String userText,
                                               boolean enableRag,
                                               VoiceQueryRoutingService.RagRoute route) {
        if (!enableRag || !StringUtils.hasText(userText)) {
            return Mono.just(RagContext.empty());
        }
        return switch (route) {
            case SKIP -> Mono.just(RagContext.empty());
            case FAST -> ragService.retrieveFast(userText)
                    .timeout(FAST_RAG_TIMEOUT, Mono.just(RagContext.empty()));
            case HIGH_PRECISION -> ragService.retrieve(userText)
                    .timeout(highPrecisionRagTimeout(), Mono.just(RagContext.empty()));
        };
    }

    private Duration highPrecisionRagTimeout() {
        VoiceProperties.Rag rag = voiceProperties.getRag();
        long timeoutMs = rag == null ? 6000L : rag.getHighPrecisionTimeoutMs();
        return Duration.ofMillis(Math.max(1L, timeoutMs));
    }

    private Mono<StructuredQueryResult> resolveStructuredQuery(String userText, VoiceSessionRuntime runtime) {
        if (!StringUtils.hasText(userText)) {
            return Mono.just(StructuredQueryResult.noMatch());
        }
        return Mono.fromCallable(() -> structuredDataQueryService.query(
                        userText,
                        runtime == null ? null : runtime.getLastStructuredQueryContext()
                ))
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(structuredTimeout(), Mono.fromSupplier(() -> StructuredQueryResult.fallback("timeout")))
                .onErrorResume(ex -> {
                    log.warn("Structured data query failed. error={}", ex.getMessage());
                    return Mono.just(StructuredQueryResult.fallback("exception"));
                });
    }

    private Duration structuredTimeout() {
        VoiceProperties.Structured structured = voiceProperties.getStructured();
        long timeoutMs = structured == null ? 300L : structured.getTimeoutMs();
        return Duration.ofMillis(Math.max(1L, timeoutMs));
    }

    private VoiceQueryRoutingService.RagRoute resolveRealtimeRagRoute(String userText, boolean enableRag) {
        if (!enableRag || !StringUtils.hasText(userText)) {
            return VoiceQueryRoutingService.RagRoute.SKIP;
        }
        return voiceQueryRoutingService.decideRoute(userText, true);
    }

    private void sendStructuredResult(VoiceSessionRuntime runtime, long turnId, StructuredQueryResult result) {
        sendEvent(runtime, "structured.result", turnId, structuredStatusText(result), structuredMeta(result));
    }

    private String structuredStatusText(StructuredQueryResult result) {
        if (result == null || result.status() == null) {
            return "fallback";
        }
        return switch (result.status()) {
            case HIT -> "hit";
            case NOT_FOUND -> "not_found";
            case FALLBACK -> "fallback";
            case NO_MATCH -> "no_match";
        };
    }

    private Map<String, Object> structuredMeta(StructuredQueryResult result) {
        Map<String, Object> meta = new LinkedHashMap<>();
        if (result == null) {
            meta.put("reason", "null_result");
            return meta;
        }
        meta.put("dataType", StringUtils.hasText(result.dataType()) ? result.dataType() : "");
        meta.put("queryType", StringUtils.hasText(result.queryType()) ? result.queryType() : "");
        meta.put("identifiers", result.identifiers());
        meta.put("references", result.references());
        meta.put("reason", StringUtils.hasText(result.reason()) ? result.reason() : "");
        return meta;
    }

    private String sanitizeForSpeech(String rawText) {
        return voiceSpeechTextFormatter.sanitizeForSpeech(rawText);
    }

    private String normalizeForTts(String text) {
        return voiceSpeechTextFormatter.normalizeForTts(text);
    }

    private void finishAssistantTurn(VoiceSessionRuntime runtime, long turnId, VoiceAssistantTurnTracker tracker) {
        if (tracker == null || !tracker.markFinalized()) {
            return;
        }
        runtime.clearSpeakingTurnId(turnId);
        markAudioDiscardCooldown(runtime);
        if (runtime.currentTurnId() == turnId && runtime.getState() != VoiceSessionState.LISTENING) {
            runtime.setState(VoiceSessionState.LISTENING);
            sendState(runtime, turnId, VoiceSessionState.LISTENING);
        }
        sendEvent(runtime, "turn.metrics", turnId, "", tracker.metrics(System.currentTimeMillis()));
        runtime.clearActiveTurnTracker(tracker);
    }

    private Map<String, Object> phaseMeta(String phase, Map<String, Object> meta) {
        Map<String, Object> merged = new LinkedHashMap<>();
        if (meta != null && !meta.isEmpty()) {
            merged.putAll(meta);
        }
        if (StringUtils.hasText(phase)) {
            merged.put("phase", phase);
        }
        return merged;
    }

    private void sendState(VoiceSessionRuntime runtime, long turnId, VoiceSessionState state) {
        voiceSessionMessenger.sendState(runtime, turnId, state);
    }

    private void sendEvent(VoiceSessionRuntime runtime, String type, long turnId, String text, Map<String, Object> meta) {
        voiceSessionMessenger.sendEvent(runtime, type, turnId, text, meta);
    }

    private void sendAudio(VoiceSessionRuntime runtime, long turnId, byte[] audioChunk) {
        voiceSessionMessenger.sendAudio(runtime, turnId, audioChunk);
    }

    private record InterruptOutcome(long turnId,
                                    boolean ttsInterruptedEmitted,
                                    boolean sessionInterruptedEmitted) {

        private static InterruptOutcome none() {
            return new InterruptOutcome(0L, false, false);
        }
    }

    private record RagStageResult(VoiceQueryRoutingService.RagRoute route, RagContext ragContext) {
    }
}
