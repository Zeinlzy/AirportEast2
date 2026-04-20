package com.qtz.airporteast2.voice.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

public class VoiceAssistantTurnTracker {

    private final long turnId;
    private final long startedAtMs;
    private final AtomicBoolean primaryCompleted = new AtomicBoolean(false);
    private final AtomicBoolean supplementStarted = new AtomicBoolean(false);
    private final AtomicBoolean ragCompleted = new AtomicBoolean(false);
    private final AtomicBoolean interrupted = new AtomicBoolean(false);
    private final AtomicBoolean finalized = new AtomicBoolean(false);
    private final AtomicBoolean ragDeferred = new AtomicBoolean(false);
    private final AtomicLong structuredMs = new AtomicLong(0L);
    private final AtomicLong ragMs = new AtomicLong(0L);
    private final AtomicLong primaryStartedAtMs = new AtomicLong(0L);
    private final AtomicLong primaryFirstTokenAtMs = new AtomicLong(0L);
    private final AtomicLong primaryFirstAudioAtMs = new AtomicLong(0L);
    private final AtomicReference<String> ragRoute = new AtomicReference<>("skip");

    public VoiceAssistantTurnTracker(long turnId, long startedAtMs) {
        this.turnId = turnId;
        this.startedAtMs = startedAtMs;
    }

    public long turnId() {
        return turnId;
    }

    public long startedAtMs() {
        return startedAtMs;
    }

    public void setStructuredMs(long durationMs) {
        structuredMs.set(Math.max(0L, durationMs));
    }

    public void setRagMs(long durationMs) {
        ragMs.set(Math.max(0L, durationMs));
    }

    public void setRagRoute(String route) {
        ragRoute.set(route == null || route.isBlank() ? "skip" : route);
    }

    public void setRagDeferred(boolean deferred) {
        ragDeferred.set(deferred);
    }

    public boolean markPrimaryStarted(long nowMs) {
        return primaryStartedAtMs.compareAndSet(0L, nowMs);
    }

    public boolean hasPrimaryStarted() {
        return primaryStartedAtMs.get() > 0L;
    }

    public boolean markPrimaryFirstToken(long nowMs) {
        return primaryFirstTokenAtMs.compareAndSet(0L, nowMs);
    }

    public boolean markPrimaryFirstAudio(long nowMs) {
        return primaryFirstAudioAtMs.compareAndSet(0L, nowMs);
    }

    public void markPrimaryCompleted() {
        primaryCompleted.set(true);
    }

    public boolean isPrimaryCompleted() {
        return primaryCompleted.get();
    }

    public boolean markSupplementStarted() {
        return supplementStarted.compareAndSet(false, true);
    }

    public boolean isSupplementStarted() {
        return supplementStarted.get();
    }

    public void markRagCompleted() {
        ragCompleted.set(true);
    }

    public boolean isRagCompleted() {
        return ragCompleted.get();
    }

    public void markInterrupted() {
        interrupted.set(true);
    }

    public boolean isInterrupted() {
        return interrupted.get();
    }

    public boolean markFinalized() {
        return finalized.compareAndSet(false, true);
    }

    public Map<String, Object> metrics(long finishedAtMs) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("structuredMs", structuredMs.get());
        meta.put("ragMs", ragMs.get());
        meta.put("ragRoute", ragRoute.get());
        meta.put("ragDeferred", ragDeferred.get());
        meta.put("primaryFirstTokenMs", elapsedFromStart(primaryFirstTokenAtMs.get()));
        meta.put("primaryFirstAudioMs", elapsedFromStart(primaryFirstAudioAtMs.get()));
        meta.put("supplementStarted", supplementStarted.get());
        meta.put("interrupted", interrupted.get());
        meta.put("totalMs", Math.max(0L, finishedAtMs - startedAtMs));
        return meta;
    }

    private Long elapsedFromStart(long timestampMs) {
        if (timestampMs <= 0L) {
            return null;
        }
        return Math.max(0L, timestampMs - startedAtMs);
    }
}
