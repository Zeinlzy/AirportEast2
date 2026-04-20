package com.qtz.airporteast2.voice.service;

import com.qtz.airporteast2.voice.service.model.VoiceSessionState;
import com.qtz.airporteast2.voice.service.model.StructuredQueryContext;
import org.springframework.web.socket.WebSocketSession;
import reactor.core.Disposable;

import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

public class VoiceSessionRuntime {

    private final String sessionId;
    private final WebSocketSession webSocketSession;
    private final Object audioLock = new Object();
    private final AtomicReference<VoiceSessionState> state = new AtomicReference<>(VoiceSessionState.LISTENING);
    private final AtomicLong turnCounter = new AtomicLong(0L);
    private final AtomicLong lastPartialAt = new AtomicLong(0L);
    private final AtomicBoolean partialInFlight = new AtomicBoolean(false);
    private final AtomicReference<VoiceAssistantTurnTracker> activeTurnTracker = new AtomicReference<>(null);

    private volatile Disposable asrEventDisposable;
    private final AtomicReference<Disposable> assistantDisposable = new AtomicReference<>(null);
    private final AtomicLong speakingTurnId = new AtomicLong(0L);
    private final AtomicLong discardAudioUntilMs = new AtomicLong(0L);
    private volatile boolean ragEnabled = true;
    private volatile boolean speechDetected = false;
    private volatile long speechStartAtMs = 0L;
    private volatile long lastVoiceAtMs = 0L;
    private volatile StructuredQueryContext lastStructuredQueryContext;
    private int pendingSpeechBytes = 0;

    private ByteArrayOutputStream audioBuffer = new ByteArrayOutputStream();
    private final ArrayDeque<byte[]> preSpeechAudio = new ArrayDeque<>();
    private int preSpeechAudioBytes = 0;

    public VoiceSessionRuntime(String sessionId, WebSocketSession webSocketSession) {
        this.sessionId = sessionId;
        this.webSocketSession = webSocketSession;
    }

    public String getSessionId() {
        return sessionId;
    }

    public WebSocketSession getWebSocketSession() {
        return webSocketSession;
    }

    public VoiceSessionState getState() {
        return state.get();
    }

    public void setState(VoiceSessionState newState) {
        state.set(newState);
    }

    public boolean compareAndSetState(VoiceSessionState expected, VoiceSessionState update) {
        return state.compareAndSet(expected, update);
    }

    public long nextTurnId() {
        return turnCounter.incrementAndGet();
    }

    public long currentTurnId() {
        return turnCounter.get();
    }

    public void appendAudio(byte[] chunk, int maxAudioBytes) {
        synchronized (audioLock) {
            if (audioBuffer.size() + chunk.length > maxAudioBytes) {
                return;
            }
            audioBuffer.write(chunk, 0, chunk.length);
        }
    }

    public int audioSize() {
        synchronized (audioLock) {
            return audioBuffer.size();
        }
    }

    public byte[] snapshotAudio() {
        synchronized (audioLock) {
            return audioBuffer.toByteArray();
        }
    }

    public byte[] drainAudio() {
        synchronized (audioLock) {
            byte[] out = audioBuffer.toByteArray();
            audioBuffer = new ByteArrayOutputStream();
            clearPreSpeechAudioLocked();
            return out;
        }
    }

    public void resetAudio() {
        synchronized (audioLock) {
            audioBuffer = new ByteArrayOutputStream();
            clearPreSpeechAudioLocked();
            pendingSpeechBytes = 0;
        }
    }

    public void bufferPreSpeechAudio(byte[] chunk, int maxBytes) {
        if (chunk == null || chunk.length == 0 || maxBytes <= 0) {
            return;
        }
        synchronized (audioLock) {
            preSpeechAudio.addLast(chunk.clone());
            preSpeechAudioBytes += chunk.length;
            while (preSpeechAudioBytes > maxBytes && !preSpeechAudio.isEmpty()) {
                byte[] removed = preSpeechAudio.removeFirst();
                preSpeechAudioBytes -= removed.length;
            }
        }
    }

    public byte[] consumePreSpeechAudio() {
        synchronized (audioLock) {
            if (preSpeechAudio.isEmpty()) {
                return new byte[0];
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(preSpeechAudioBytes);
            for (byte[] chunk : preSpeechAudio) {
                out.write(chunk, 0, chunk.length);
            }
            clearPreSpeechAudioLocked();
            return out.toByteArray();
        }
    }

    public boolean confirmSpeechStart(byte[] chunk, boolean isSpeech, int requiredBytes) {
        synchronized (audioLock) {
            if (!isSpeech || chunk == null || chunk.length == 0) {
                pendingSpeechBytes = 0;
                return false;
            }
            pendingSpeechBytes += chunk.length;
            return pendingSpeechBytes >= Math.max(1, requiredBytes);
        }
    }

    public long getLastPartialAt() {
        return lastPartialAt.get();
    }

    public void setLastPartialAt(long ts) {
        lastPartialAt.set(ts);
    }

    public AtomicBoolean getPartialInFlight() {
        return partialInFlight;
    }

    public Disposable getAsrEventDisposable() {
        return asrEventDisposable;
    }

    public void setAsrEventDisposable(Disposable asrEventDisposable) {
        this.asrEventDisposable = asrEventDisposable;
    }

    public void disposeAsrEventDisposable() {
        Disposable disposable = asrEventDisposable;
        asrEventDisposable = null;
        if (disposable != null && !disposable.isDisposed()) {
            disposable.dispose();
        }
    }

    public boolean isRagEnabled() {
        return ragEnabled;
    }

    public void setRagEnabled(boolean ragEnabled) {
        this.ragEnabled = ragEnabled;
    }

    public boolean isSpeechDetected() {
        return speechDetected;
    }

    public long getSpeechStartAtMs() {
        return speechStartAtMs;
    }

    public long getLastVoiceAtMs() {
        return lastVoiceAtMs;
    }

    public void markVoiceFrame(long nowMs) {
        lastVoiceAtMs = nowMs;
        if (!speechDetected) {
            speechDetected = true;
            speechStartAtMs = nowMs;
        }
    }

    public long speechDurationMs(long nowMs) {
        if (!speechDetected || speechStartAtMs <= 0) {
            return 0L;
        }
        return nowMs - speechStartAtMs;
    }

    public long silenceDurationMs(long nowMs) {
        if (!speechDetected || lastVoiceAtMs <= 0) {
            return 0L;
        }
        return nowMs - lastVoiceAtMs;
    }

    public void resetVadState() {
        speechDetected = false;
        speechStartAtMs = 0L;
        lastVoiceAtMs = 0L;
        synchronized (audioLock) {
            pendingSpeechBytes = 0;
        }
    }

    public StructuredQueryContext getLastStructuredQueryContext() {
        return lastStructuredQueryContext;
    }

    public void setLastStructuredQueryContext(StructuredQueryContext lastStructuredQueryContext) {
        this.lastStructuredQueryContext = lastStructuredQueryContext;
    }

    public void clearLastStructuredQueryContext() {
        this.lastStructuredQueryContext = null;
    }

    public long getSpeakingTurnId() {
        return speakingTurnId.get();
    }

    public void setSpeakingTurnId(long turnId) {
        speakingTurnId.set(turnId);
    }

    public void clearSpeakingTurnId(long turnId) {
        speakingTurnId.compareAndSet(turnId, 0L);
    }

    public void discardAudioUntil(long timestampMs) {
        discardAudioUntilMs.updateAndGet(current -> Math.max(current, timestampMs));
    }

    public boolean shouldDiscardAudio(long nowMs) {
        return nowMs < discardAudioUntilMs.get();
    }

    public void setAssistantDisposable(Disposable disposable) {
        Disposable previous = assistantDisposable.getAndSet(disposable);
        if (previous != null && !previous.isDisposed()) {
            previous.dispose();
        }
    }

    public void clearAssistantDisposable(Disposable disposable) {
        assistantDisposable.compareAndSet(disposable, null);
    }

    public boolean cancelAssistant() {
        VoiceAssistantTurnTracker tracker = activeTurnTracker.get();
        if (tracker != null) {
            tracker.markInterrupted();
        }
        Disposable disposable = assistantDisposable.getAndSet(null);
        if (disposable == null) {
            return false;
        }
        if (!disposable.isDisposed()) {
            disposable.dispose();
        }
        return true;
    }

    public VoiceAssistantTurnTracker beginAssistantTurn(long turnId, long startedAtMs) {
        VoiceAssistantTurnTracker tracker = new VoiceAssistantTurnTracker(turnId, startedAtMs);
        activeTurnTracker.set(tracker);
        return tracker;
    }

    public VoiceAssistantTurnTracker getActiveTurnTracker() {
        return activeTurnTracker.get();
    }

    public VoiceAssistantTurnTracker getActiveTurnTracker(long turnId) {
        VoiceAssistantTurnTracker tracker = activeTurnTracker.get();
        return tracker != null && tracker.turnId() == turnId ? tracker : null;
    }

    public void clearActiveTurnTracker(VoiceAssistantTurnTracker tracker) {
        if (tracker != null) {
            activeTurnTracker.compareAndSet(tracker, null);
        }
    }

    private void clearPreSpeechAudioLocked() {
        preSpeechAudio.clear();
        preSpeechAudioBytes = 0;
    }
}
