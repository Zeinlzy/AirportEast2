package com.qtz.airporteast2.voice.service;

import com.qtz.airporteast2.voice.config.VoiceProperties;

public class RmsVoiceActivityDetector implements VoiceActivityDetector {

    private final VoiceProperties voiceProperties;

    public RmsVoiceActivityDetector(VoiceProperties voiceProperties) {
        this.voiceProperties = voiceProperties;
    }

    @Override
    public boolean isSpeech(byte[] pcmBytes) {
        return computePcmRms(pcmBytes) >= voiceProperties.getVad().getEnergyThreshold();
    }

    double computePcmRms(byte[] pcmBytes) {
        if (pcmBytes == null || pcmBytes.length < 2) {
            return 0.0d;
        }

        long sampleCount = pcmBytes.length / 2;
        double sumSquare = 0.0d;
        for (int i = 0; i + 1 < pcmBytes.length; i += 2) {
            short sample = (short) ((pcmBytes[i] & 0xFF) | ((pcmBytes[i + 1] & 0xFF) << 8));
            double normalized = sample / 32768.0d;
            sumSquare += normalized * normalized;
        }
        return Math.sqrt(sumSquare / sampleCount);
    }
}

