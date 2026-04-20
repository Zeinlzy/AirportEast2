package com.qtz.airporteast2.voice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.voice.config.VoiceProperties;
import com.qtz.airporteast2.voice.service.model.ClientControlMessage;
import com.qtz.airporteast2.voice.service.model.RagContext;
import com.qtz.airporteast2.voice.service.model.ServerEventMessage;
import com.qtz.airporteast2.voice.service.model.StructuredQueryResult;
import com.qtz.airporteast2.voice.service.model.VoicePipelineResult;
import com.qtz.airporteast2.voice.service.model.VoiceSessionState;
import com.qtz.airporteast2.voice.service.model.VoiceTextStreamChunk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.WebSocketSession;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VoiceOrchestratorServiceTest {

    private AsrClient asrClient;
    private RagService ragService;
    private LlmClient llmClient;
    private TtsClient ttsClient;
    private VoiceProperties voiceProperties;
    private VoiceActivityDetector voiceActivityDetector;
    private CapturingVoiceSessionMessenger voiceSessionMessenger;
    private VoiceOrchestratorService service;

    @BeforeEach
    void setUp() {
        voiceProperties = new VoiceProperties();
        asrClient = mock(AsrClient.class);
        ragService = mock(RagService.class);
        llmClient = mock(LlmClient.class);
        ttsClient = mock(TtsClient.class);
        voiceActivityDetector = mock(VoiceActivityDetector.class);
        voiceSessionMessenger = new CapturingVoiceSessionMessenger();

        service = new VoiceOrchestratorService(
                voiceProperties,
                asrClient,
                ragService,
                llmClient,
                ttsClient,
                new VoiceQueryRoutingService(),
                StructuredDataQueryService.disabled(),
                new VoiceSpeechTextFormatter(),
                voiceSessionMessenger,
                voiceActivityDetector
        );
    }

    @Test
    void runPipelineSkipsRagForAssistantMetaQuery() {
        String query = "请用一句话介绍你自己";
        when(llmClient.streamReply(eq(query), any(RagContext.class), eq("rest"), eq(0L)))
                .thenReturn(Flux.just("你好，有什么可以帮你？"));

        VoicePipelineResult result = service.runPipeline(new byte[0], query, true, false)
                .block(Duration.ofSeconds(5));

        assertNotNull(result);
        assertTrue(result.references().isEmpty());
        verify(ragService, never()).retrieve(any());
        verify(ragService, never()).retrieveFast(any());
    }

    @Test
    void streamTextPipelineForcesHighPrecisionForDocumentDetailQuery() {
        String query = "员工手册第3章第2节关于请假的规定是什么";
        RagContext ragContext = new RagContext(true, List.of("员工手册-请假"), "1. test");
        when(ragService.retrieve(query)).thenReturn(Mono.just(ragContext));
        when(llmClient.streamReplyFast(eq(query), eq(ragContext), eq("rest"), eq(0L)))
                .thenReturn(Flux.just("按制度执行"));

        List<VoiceTextStreamChunk> chunks = service.streamTextPipeline(query, true)
                .collectList()
                .block(Duration.ofSeconds(5));

        assertNotNull(chunks);
        assertFalse(chunks.isEmpty());
        assertEquals("done", chunks.get(chunks.size() - 1).type());
        assertEquals(List.of("员工手册-请假"), chunks.get(chunks.size() - 1).references());
        verify(ragService).retrieve(query);
        verify(ragService, never()).retrieveFast(any());
    }

    @Test
    void streamTextPipelineUsesFastRetrievalForGeneralQuery() {
        String query = "值机柜台几点开始办理";
        RagContext ragContext = new RagContext(true, List.of("值机说明"), "1. test");
        when(ragService.retrieveFast(query)).thenReturn(Mono.just(ragContext));
        when(llmClient.streamReplyFast(eq(query), eq(ragContext), eq("rest"), eq(0L)))
                .thenReturn(Flux.just("通常提前两小时开放"));

        List<VoiceTextStreamChunk> chunks = service.streamTextPipeline(query, true)
                .collectList()
                .block(Duration.ofSeconds(5));

        assertNotNull(chunks);
        assertFalse(chunks.isEmpty());
        assertEquals("done", chunks.get(chunks.size() - 1).type());
        verify(ragService).retrieveFast(query);
        verify(ragService, never()).retrieve(query);
    }

    @Test
    void handleControlUserTextUsesFastRetrievalForRealtimeGeneralQuery() throws Exception {
        String sessionId = "session-realtime-fast";
        String query = "值机柜台几点开始办理";
        byte[] chunkA = new byte[]{1, 2};
        byte[] chunkB = new byte[]{3, 4};
        when(ragService.retrieveFast(query))
                .thenReturn(Mono.delay(Duration.ofMillis(80)).thenReturn(RagContext.empty()));
        when(llmClient.streamReplyFast(eq(query), eq(RagContext.empty()), eq(sessionId), eq(1L)))
                .thenReturn(Flux.just("通常提前两小时开放。"));
        when(ttsClient.synthesize(any(String.class), eq(sessionId), eq(1L)))
                .thenReturn(Flux.just(chunkA, chunkB));

        registerStreamingSession(sessionId);
        voiceSessionMessenger.clear();

        ClientControlMessage message = new ClientControlMessage();
        message.setType("user.text");
        message.setText(query);
        service.handleControl(sessionId, message);
        awaitCondition(() -> voiceSessionMessenger.countType("turn.metrics") >= 1, 2000L);

        verify(ragService).retrieveFast(query);
        verify(ragService, never()).retrieve(query);
        verify(llmClient).streamReplyFast(eq(query), eq(RagContext.empty()), eq(sessionId), eq(1L));

        assertTrue(voiceSessionMessenger.indexOfTypeAndPhase("llm.start", "primary") >= 0);
        assertTrue(voiceSessionMessenger.indexOfType("rag.result")
                < voiceSessionMessenger.indexOfTypeAndPhase("llm.start", "primary"));

        ServerEventMessage ttsStart = voiceSessionMessenger.firstEventOfTypeAndPhase("tts.start", "primary");
        assertNotNull(ttsStart);
        assertEquals("pcm_s16le", ttsStart.meta().get("audioFormat"));
        assertEquals(voiceProperties.getAudioSampleRate(), ttsStart.meta().get("sampleRate"));
        assertEquals(1, ttsStart.meta().get("channels"));
        assertEquals(16, ttsStart.meta().get("bitsPerSample"));

        assertEquals(2, voiceSessionMessenger.audioChunks().size());
        assertArrayEquals(chunkA, voiceSessionMessenger.audioChunks().get(0));
        assertArrayEquals(chunkB, voiceSessionMessenger.audioChunks().get(1));

        ServerEventMessage metrics = voiceSessionMessenger.firstEventOfType("turn.metrics");
        assertNotNull(metrics);
        assertEquals("fast", metrics.meta().get("ragRoute"));
        assertEquals(Boolean.FALSE, metrics.meta().get("ragDeferred"));
        assertEquals(Boolean.FALSE, metrics.meta().get("supplementStarted"));
        assertTrue(metrics.meta().containsKey("structuredMs"));
        assertTrue(metrics.meta().containsKey("ragMs"));
        assertTrue(metrics.meta().containsKey("primaryFirstTokenMs"));
        assertTrue(metrics.meta().containsKey("primaryFirstAudioMs"));
    }

    @Test
    void handleControlUserTextWaitsForHighPrecisionRagBeforeSinglePrimaryAnswer() throws Exception {
        String sessionId = "session-realtime-rag-first";
        String query = "员工手册第2章第3节关于请假的规定是什么";
        RagContext ragContext = new RagContext(true, List.of("员工手册-请假说明"), "1. test");

        when(ragService.retrieve(query))
                .thenReturn(Mono.delay(Duration.ofMillis(120)).thenReturn(ragContext));
        when(llmClient.streamReplyFast(eq(query), eq(ragContext), eq(sessionId), eq(1L)))
                .thenReturn(Flux.just("根据手册，请假需提前申请。"));
        when(ttsClient.synthesize(any(String.class), eq(sessionId), eq(1L)))
                .thenReturn(Flux.just(new byte[]{8}));

        registerStreamingSession(sessionId);
        voiceSessionMessenger.clear();

        ClientControlMessage message = new ClientControlMessage();
        message.setType("user.text");
        message.setText(query);
        service.handleControl(sessionId, message);

        awaitCondition(() -> voiceSessionMessenger.countTypeAndPhase("assistant.text", "primary") >= 1, 2000L);
        awaitCondition(() -> voiceSessionMessenger.countType("turn.metrics") >= 1, 2000L);

        verify(ragService).retrieve(query);
        verify(ragService, never()).retrieveFast(query);
        verify(llmClient).streamReplyFast(eq(query), eq(ragContext), eq(sessionId), eq(1L));

        assertTrue(voiceSessionMessenger.indexOfTypeAndPhase("llm.start", "primary") >= 0);
        assertTrue(voiceSessionMessenger.indexOfType("rag.result")
                < voiceSessionMessenger.indexOfTypeAndPhase("llm.start", "primary"));
        assertEquals(0, voiceSessionMessenger.countType("rag.deferred"));
        assertEquals(0, voiceSessionMessenger.countTypeAndPhase("assistant.text", "supplement"));
        assertEquals(1, voiceSessionMessenger.countTypeAndPhase("assistant.text", "primary"));

        ServerEventMessage ragResult = voiceSessionMessenger.firstEventOfType("rag.result");
        assertNotNull(ragResult);
        assertEquals("high_precision", ragResult.meta().get("route"));
        assertEquals(Boolean.FALSE, ragResult.meta().get("deferred"));

        ServerEventMessage primaryText = voiceSessionMessenger.firstEventOfTypeAndPhase("assistant.text", "primary");
        assertNotNull(primaryText);
        assertEquals("根据手册，请假需提前申请。", primaryText.text());

        ServerEventMessage metrics = voiceSessionMessenger.firstEventOfType("turn.metrics");
        assertNotNull(metrics);
        assertEquals("high_precision", metrics.meta().get("ragRoute"));
        assertEquals(Boolean.FALSE, metrics.meta().get("ragDeferred"));
        assertEquals(Boolean.FALSE, metrics.meta().get("supplementStarted"));
    }

    @Test
    void handleControlInterruptCancelsRealtimePrimaryAfterRagCompletes() throws Exception {
        String sessionId = "session-interrupt-active";
        String query = "员工手册第2章第3节关于请假的规定是什么";
        AtomicBoolean primaryCancelled = new AtomicBoolean(false);
        AtomicBoolean ttsCancelled = new AtomicBoolean(false);
        RagContext ragContext = new RagContext(true, List.of("员工手册-请假说明"), "1. test");

        when(asrClient.resetStream(eq(sessionId))).thenReturn(Mono.empty());
        when(ragService.retrieve(query))
                .thenReturn(Mono.just(ragContext));
        when(llmClient.streamReplyFast(eq(query), eq(ragContext), eq(sessionId), eq(1L)))
                .thenReturn(Flux.concat(Flux.just("第一句。"), Flux.<String>never())
                        .doOnCancel(() -> primaryCancelled.set(true)));
        when(ttsClient.synthesize(any(String.class), eq(sessionId), eq(1L)))
                .thenReturn(Flux.<byte[]>never().doOnCancel(() -> ttsCancelled.set(true)));

        VoiceSessionRuntime runtime = registerStreamingSession(sessionId);
        voiceSessionMessenger.clear();

        ClientControlMessage userText = new ClientControlMessage();
        userText.setType("user.text");
        userText.setText(query);
        service.handleControl(sessionId, userText);

        awaitCondition(() -> voiceSessionMessenger.countType("tts.start") >= 1, 2000L);

        ClientControlMessage interrupt = new ClientControlMessage();
        interrupt.setType("interrupt");
        service.handleControl(sessionId, interrupt);

        awaitCondition(() -> voiceSessionMessenger.countType("session.interrupted") >= 1, 2000L);
        awaitCondition(() -> voiceSessionMessenger.countType("turn.metrics") >= 1, 2000L);

        assertTrue(ttsCancelled.get());
        assertTrue(primaryCancelled.get());
        assertEquals(VoiceSessionState.LISTENING, runtime.getState());
        assertEquals(1, voiceSessionMessenger.countType("tts.interrupt"));
        assertEquals(1, voiceSessionMessenger.countType("session.interrupted"));
        assertEquals(0, voiceSessionMessenger.countTypeAndPhase("llm.start", "supplement"));
        assertEquals(0, voiceSessionMessenger.countType("llm.end"));

        ServerEventMessage metrics = voiceSessionMessenger.firstEventOfType("turn.metrics");
        assertNotNull(metrics);
        assertEquals(Boolean.TRUE, metrics.meta().get("interrupted"));
    }

    @Test
    void handleControlInterruptEmitsEventsWithoutDisposableRace() throws Exception {
        String sessionId = "session-interrupt";
        when(asrClient.resetStream(eq(sessionId))).thenReturn(Mono.empty());
        VoiceSessionRuntime runtime = registerStreamingSession(sessionId);
        voiceSessionMessenger.clear();

        runtime.setState(VoiceSessionState.SPEAKING);
        runtime.setSpeakingTurnId(7L);

        ClientControlMessage message = new ClientControlMessage();
        message.setType("interrupt");
        service.handleControl(sessionId, message);

        assertEquals(VoiceSessionState.LISTENING, runtime.getState());
        assertEquals(0L, runtime.getSpeakingTurnId());
        assertEquals(1, voiceSessionMessenger.countType("tts.interrupt"));
        assertEquals(1, voiceSessionMessenger.countType("session.interrupted"));

        ServerEventMessage ttsInterrupted = voiceSessionMessenger.firstEventOfType("tts.interrupt");
        ServerEventMessage sessionInterrupted = voiceSessionMessenger.firstEventOfType("session.interrupted");
        assertNotNull(ttsInterrupted);
        assertNotNull(sessionInterrupted);
        assertEquals(7L, ttsInterrupted.turnId());
        assertEquals(7L, sessionInterrupted.turnId());
        assertEquals("user.interrupt", ttsInterrupted.meta().get("reason"));
        assertEquals("user.interrupt", sessionInterrupted.meta().get("reason"));
    }

    @Test
    void runPipelineReturnsStructuredAnswerWithoutRagOrLlm() {
        String query = "Z445 状态怎么样";
        StructuredDataQueryService structuredDataQueryService = mock(StructuredDataQueryService.class);
        service = new VoiceOrchestratorService(
                new VoiceProperties(),
                asrClient,
                ragService,
                llmClient,
                ttsClient,
                new VoiceQueryRoutingService(),
                structuredDataQueryService,
                new VoiceSpeechTextFormatter(),
                voiceSessionMessenger,
                voiceActivityDetector
        );
        when(structuredDataQueryService.query(eq(query), isNull()))
                .thenReturn(new StructuredQueryResult(
                        StructuredQueryResult.Status.HIT,
                        "Z445：状态：已完成。",
                        "Z445：状态：已完成。",
                        "pile",
                        "record",
                        List.of("Z445"),
                        List.of("来源：桩基施工记录表 pile_construction_log"),
                        "",
                        null
                ));

        VoicePipelineResult result = service.runPipeline(new byte[0], query, true, false)
                .block(Duration.ofSeconds(5));

        assertNotNull(result);
        assertEquals("Z445：状态：已完成。", result.responseText());
        assertEquals(List.of("来源：桩基施工记录表 pile_construction_log"), result.references());
        verify(ragService, never()).retrieve(any());
        verify(ragService, never()).retrieveFast(any());
        verify(llmClient, never()).streamReply(any(), any(), any(), anyLong());
    }

    @Test
    void handleAudioFrameDiscardsDuringSpeakingWithoutBargeInOrAsr() throws Exception {
        VoiceSessionRuntime runtime = registerStreamingSession("session-speaking");
        runtime.setState(VoiceSessionState.SPEAKING);

        service.handleAudioFrame("session-speaking", voicedPcmFrame());

        assertEquals(0, runtime.audioSize());
        verify(asrClient, never()).sendAudioChunk(eq("session-speaking"), any(byte[].class));
        verify(voiceActivityDetector, never()).isSpeech(any(byte[].class));
    }

    @Test
    void handleAudioFrameDiscardsDuringCooldownThenResumes() throws Exception {
        VoiceSessionRuntime runtime = registerStreamingSession("session-cooldown");
        runtime.setState(VoiceSessionState.LISTENING);
        runtime.discardAudioUntil(System.currentTimeMillis() + 40L);
        when(asrClient.sendAudioChunk(eq("session-cooldown"), any(byte[].class))).thenReturn(Mono.empty());
        when(voiceActivityDetector.isSpeech(any(byte[].class))).thenReturn(true);

        service.handleAudioFrame("session-cooldown", voicedPcmFrame());
        assertEquals(0, runtime.audioSize());
        verify(asrClient, never()).sendAudioChunk(eq("session-cooldown"), any(byte[].class));

        Thread.sleep(80L);

        feedSpeechFrames("session-cooldown", requiredSpeechStartFrames(), this::voicedPcmFrame);
        assertTrue(runtime.audioSize() > 0);
        verify(asrClient).sendAudioChunk(eq("session-cooldown"), any(byte[].class));
        verify(voiceActivityDetector, times(requiredSpeechStartFrames())).isSpeech(any(byte[].class));
    }

    @Test
    void handleAudioFrameKeepsNoiseOutOfAsrUntilSpeechStarts() throws Exception {
        VoiceSessionRuntime runtime = registerStreamingSession("session-preroll-gate");
        runtime.setState(VoiceSessionState.LISTENING);
        when(asrClient.sendAudioChunk(eq("session-preroll-gate"), any(byte[].class))).thenReturn(Mono.empty());
        when(voiceActivityDetector.isSpeech(any(byte[].class))).thenReturn(false);

        service.handleAudioFrame("session-preroll-gate", voicedPcmFrame());

        assertEquals(0, runtime.audioSize());
        verify(asrClient, never()).sendAudioChunk(eq("session-preroll-gate"), any(byte[].class));
    }

    @Test
    void handleAudioFrameReplaysShortPrerollWhenSpeechStarts() throws Exception {
        VoiceSessionRuntime runtime = registerStreamingSession("session-preroll-replay");
        runtime.setState(VoiceSessionState.LISTENING);
        when(asrClient.sendAudioChunk(eq("session-preroll-replay"), any(byte[].class))).thenReturn(Mono.empty());
        AtomicInteger detectCall = new AtomicInteger();
        when(voiceActivityDetector.isSpeech(any(byte[].class))).thenAnswer(inv -> detectCall.getAndIncrement() > 0);

        byte[] noiseFrame = voicedPcmFrame();
        byte[] speechFrame = anotherVoicedPcmFrame();

        service.handleAudioFrame("session-preroll-replay", noiseFrame);
        for (int i = 0; i < requiredSpeechStartFrames(); i++) {
            service.handleAudioFrame("session-preroll-replay", speechFrame);
        }

        byte[] buffered = runtime.snapshotAudio();
        assertEquals(noiseFrame.length + speechFrame.length * requiredSpeechStartFrames(), buffered.length);
        assertArrayEquals(noiseFrame, Arrays.copyOfRange(buffered, 0, noiseFrame.length));
        for (int offset = noiseFrame.length; offset < buffered.length; offset += speechFrame.length) {
            assertArrayEquals(speechFrame, Arrays.copyOfRange(buffered, offset, offset + speechFrame.length));
        }
        ArgumentCaptor<byte[]> audioCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(asrClient).sendAudioChunk(eq("session-preroll-replay"), audioCaptor.capture());
        assertArrayEquals(buffered, audioCaptor.getValue());
    }

    @Test
    void sileroVadFallsBackToRmsWhenModelIsMissing() {
        VoiceProperties properties = new VoiceProperties();
        properties.getVad().setMode("silero");
        properties.getVad().setSileroModelPath("models/missing_silero_vad.onnx");
        properties.getVad().setFallbackToRms(true);

        VoiceActivityDetector detector = new SileroVoiceActivityDetector(properties);

        assertFalse(detector.isSpeech(new byte[properties.getAudioSampleRate() / 10 * 2]));
    }

    private VoiceSessionRuntime registerStreamingSession(String sessionId) throws Exception {
        when(asrClient.isStreamingEnabled()).thenReturn(true);
        when(asrClient.openStream(eq(sessionId))).thenReturn(Mono.empty());
        when(asrClient.streamEvents(eq(sessionId))).thenReturn(Flux.empty());

        WebSocketSession webSocketSession = mock(WebSocketSession.class);
        when(webSocketSession.getId()).thenReturn(sessionId);
        when(webSocketSession.isOpen()).thenReturn(false);
        service.registerSession(webSocketSession);
        return runtime(sessionId);
    }

    @SuppressWarnings("unchecked")
    private VoiceSessionRuntime runtime(String sessionId) throws Exception {
        Field field = VoiceOrchestratorService.class.getDeclaredField("sessionMap");
        field.setAccessible(true);
        Map<String, VoiceSessionRuntime> sessionMap = (Map<String, VoiceSessionRuntime>) field.get(service);
        return sessionMap.get(sessionId);
    }

    private byte[] voicedPcmFrame() {
        byte[] pcm = new byte[640];
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            pcm[i] = 0;
            pcm[i + 1] = 64;
        }
        return pcm;
    }

    private byte[] anotherVoicedPcmFrame() {
        byte[] pcm = new byte[640];
        for (int i = 0; i + 1 < pcm.length; i += 2) {
            pcm[i] = 0;
            pcm[i + 1] = 96;
        }
        return pcm;
    }

    private int requiredSpeechStartFrames() {
        int bytes = Math.max(1, (int) (voiceProperties.getVad().getSpeechStartConfirmMs()
                * voiceProperties.getAudioSampleRate() * 2L / 1000L));
        return (bytes + voicedPcmFrame().length - 1) / voicedPcmFrame().length;
    }

    private void feedSpeechFrames(String sessionId, int count, java.util.function.Supplier<byte[]> supplier) {
        for (int i = 0; i < count; i++) {
            service.handleAudioFrame(sessionId, supplier.get());
        }
    }

    private void awaitCondition(BooleanSupplier condition, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(20L);
        }
        assertTrue(condition.getAsBoolean(), "Condition was not met within " + timeoutMs + " ms");
    }

    private static final class CapturingVoiceSessionMessenger extends VoiceSessionMessenger {

        private final List<ServerEventMessage> events = new CopyOnWriteArrayList<>();
        private final List<byte[]> audioChunks = new CopyOnWriteArrayList<>();

        private CapturingVoiceSessionMessenger() {
            super(new ObjectMapper());
        }

        @Override
        public void sendState(VoiceSessionRuntime runtime, long turnId, VoiceSessionState state) {
            events.add(new ServerEventMessage(
                    "session.state",
                    runtime.getSessionId(),
                    turnId,
                    runtime.getState().name(),
                    state.name(),
                    System.currentTimeMillis(),
                    Map.of()
            ));
        }

        @Override
        public void sendEvent(VoiceSessionRuntime runtime, String type, long turnId, String text, Map<String, Object> meta) {
            events.add(new ServerEventMessage(
                    type,
                    runtime.getSessionId(),
                    turnId,
                    runtime.getState().name(),
                    text,
                    System.currentTimeMillis(),
                    meta == null ? Map.of() : meta
            ));
        }

        @Override
        public void sendAudio(VoiceSessionRuntime runtime, long turnId, byte[] audioChunk) {
            if (audioChunk == null || audioChunk.length == 0) {
                return;
            }
            audioChunks.add(Arrays.copyOf(audioChunk, audioChunk.length));
        }

        private void clear() {
            events.clear();
            audioChunks.clear();
        }

        private int countType(String type) {
            return (int) events.stream().filter(event -> type.equals(event.type())).count();
        }

        private int countTypeAndPhase(String type, String phase) {
            return (int) events.stream()
                    .filter(event -> type.equals(event.type()) && phase.equals(event.meta().get("phase")))
                    .count();
        }

        private int indexOfType(String type) {
            for (int i = 0; i < events.size(); i++) {
                if (type.equals(events.get(i).type())) {
                    return i;
                }
            }
            return -1;
        }

        private int indexOfTypeAndPhase(String type, String phase) {
            for (int i = 0; i < events.size(); i++) {
                ServerEventMessage event = events.get(i);
                if (type.equals(event.type()) && phase.equals(event.meta().get("phase"))) {
                    return i;
                }
            }
            return -1;
        }

        private ServerEventMessage firstEventOfType(String type) {
            return events.stream()
                    .filter(event -> type.equals(event.type()))
                    .findFirst()
                    .orElse(null);
        }

        private ServerEventMessage firstEventOfTypeAndPhase(String type, String phase) {
            return events.stream()
                    .filter(event -> type.equals(event.type()) && phase.equals(event.meta().get("phase")))
                    .findFirst()
                    .orElse(null);
        }

        private List<byte[]> audioChunks() {
            return audioChunks;
        }
    }
}
