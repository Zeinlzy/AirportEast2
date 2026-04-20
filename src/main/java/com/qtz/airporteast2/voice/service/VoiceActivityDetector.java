package com.qtz.airporteast2.voice.service;

public interface VoiceActivityDetector {

    boolean isSpeech(byte[] pcmBytes);

    default void reset() {
    }
}
