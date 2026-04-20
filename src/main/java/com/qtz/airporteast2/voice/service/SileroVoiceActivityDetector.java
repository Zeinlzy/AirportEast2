package com.qtz.airporteast2.voice.service;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtLoggingLevel;
import ai.onnxruntime.OrtSession;
import com.qtz.airporteast2.voice.config.VoiceProperties;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Component
public class SileroVoiceActivityDetector implements VoiceActivityDetector {

    private static final Logger log = LoggerFactory.getLogger(SileroVoiceActivityDetector.class);
    private static final String MODE_SILERO = "silero";

    private final VoiceProperties voiceProperties;
    private final RmsVoiceActivityDetector fallbackDetector;
    private final OrtEnvironment environment;
    private final OrtSession session;
    private final Set<String> inputNames;
    private final float[][][] h = new float[2][1][64];
    private final float[][][] c = new float[2][1][64];
    private final float[][][] state = new float[2][1][128];

    public SileroVoiceActivityDetector(VoiceProperties voiceProperties) {
        this.voiceProperties = voiceProperties;
        this.fallbackDetector = new RmsVoiceActivityDetector(voiceProperties);

        OrtEnvironment env = null;
        OrtSession loadedSession = null;
        if (MODE_SILERO.equalsIgnoreCase(voiceProperties.getVad().getMode())) {
            try {
                env = OrtEnvironment.getEnvironment(OrtLoggingLevel.ORT_LOGGING_LEVEL_ERROR);
                OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
                opts.setSessionLogLevel(OrtLoggingLevel.ORT_LOGGING_LEVEL_ERROR);
                loadedSession = env.createSession(copyModelToTempFile(), opts);
                log.info("Silero VAD model loaded. modelPath={}", voiceProperties.getVad().getSileroModelPath());
            } catch (Exception ex) {
                if (!voiceProperties.getVad().isFallbackToRms()) {
                    throw new IllegalStateException("Silero VAD model failed to load", ex);
                }
                log.warn("Silero VAD unavailable, fallback to RMS. modelPath={}, error={}",
                        voiceProperties.getVad().getSileroModelPath(), ex.getMessage());
            }
        }
        this.environment = env;
        this.session = loadedSession;
        this.inputNames = loadedSession == null ? Set.of() : loadedSession.getInputNames();
    }

    @Override
    public boolean isSpeech(byte[] pcmBytes) {
        if (session == null || environment == null) {
            return fallbackDetector.isSpeech(pcmBytes);
        }
        if (pcmBytes == null || pcmBytes.length < 2) {
            return false;
        }

        try {
            return isSpeechWithSilero(pcmBytes);
        } catch (Exception ex) {
            if (!voiceProperties.getVad().isFallbackToRms()) {
                throw new IllegalStateException("Silero VAD inference failed", ex);
            }
            log.debug("Silero VAD inference failed, fallback to RMS: {}", ex.getMessage());
            return fallbackDetector.isSpeech(pcmBytes);
        }
    }

    @Override
    public void reset() {
        clearState(h);
        clearState(c);
        clearState(state);
    }

    @PreDestroy
    public void close() {
        if (session != null) {
            try {
                session.close();
            } catch (OrtException ignored) {
            }
        }
    }

    private boolean isSpeechWithSilero(byte[] pcmBytes) throws Exception {
        int windowSamples = Math.max(1, (int) (voiceProperties.getAudioSampleRate()
                * Math.max(1, voiceProperties.getVad().getWindowMs()) / 1000.0d));
        float[] samples = pcm16ToFloat(pcmBytes);
        for (int offset = 0; offset < samples.length; offset += windowSamples) {
            float[][] window = new float[1][windowSamples];
            int len = Math.min(windowSamples, samples.length - offset);
            System.arraycopy(samples, offset, window[0], 0, len);
            if (inferWindow(window) >= voiceProperties.getVad().getSileroThreshold()) {
                return true;
            }
        }
        return false;
    }

    private float inferWindow(float[][] window) throws Exception {
        try (OnnxTensor inputTensor = OnnxTensor.createTensor(environment, window);
             OnnxTensor srTensor = OnnxTensor.createTensor(environment, new long[]{voiceProperties.getAudioSampleRate()});
             OnnxTensor hTensor = OnnxTensor.createTensor(environment, h);
             OnnxTensor cTensor = OnnxTensor.createTensor(environment, c);
             OnnxTensor stateTensor = OnnxTensor.createTensor(environment, state)) {
            Map<String, OnnxTensor> inputs = new LinkedHashMap<>();
            inputs.put("input", inputTensor);
            inputs.put("sr", srTensor);
            if (inputNames.contains("state")) {
                inputs.put("state", stateTensor);
            } else {
                inputs.put("h", hTensor);
                inputs.put("c", cTensor);
            }

            try (OrtSession.Result result = session.run(inputs)) {
                Object value = result.get(0).getValue();
                if (value instanceof float[][]) {
                    float[][] out = (float[][]) value;
                    if (out.length > 0 && out[0].length > 0) {
                        updateState(result);
                        return out[0][0];
                    }
                }
                if (value instanceof float[]) {
                    float[] out = (float[]) value;
                    if (out.length > 0) {
                        updateState(result);
                        return out[0];
                    }
                }
                return 0.0f;
            }
        }
    }

    private void updateState(OrtSession.Result result) throws OrtException {
        if (result.size() < 3) {
            if (result.size() >= 2 && inputNames.contains("state")) {
                Object nextState = result.get(1).getValue();
                if (nextState instanceof float[][][]) {
                    float[][][] stateValue = (float[][][]) nextState;
                    copyState(stateValue, state);
                }
            }
            return;
        }
        if (inputNames.contains("state")) {
            Object nextState = result.get(1).getValue();
            if (nextState instanceof float[][][]) {
                float[][][] stateValue = (float[][][]) nextState;
                copyState(stateValue, state);
            }
            return;
        }
        Object hn = result.get(1).getValue();
        Object cn = result.get(2).getValue();
        if (hn instanceof float[][][]) {
            float[][][] nextH = (float[][][]) hn;
            copyState(nextH, h);
        }
        if (cn instanceof float[][][]) {
            float[][][] nextC = (float[][][]) cn;
            copyState(nextC, c);
        }
    }

    private void copyState(float[][][] source, float[][][] target) {
        for (int i = 0; i < Math.min(source.length, target.length); i++) {
            for (int j = 0; j < Math.min(source[i].length, target[i].length); j++) {
                System.arraycopy(source[i][j], 0, target[i][j], 0, Math.min(source[i][j].length, target[i][j].length));
            }
        }
    }

    private void clearState(float[][][] target) {
        for (int i = 0; i < target.length; i++) {
            for (int j = 0; j < target[i].length; j++) {
                java.util.Arrays.fill(target[i][j], 0.0f);
            }
        }
    }

    private float[] pcm16ToFloat(byte[] pcmBytes) {
        float[] samples = new float[pcmBytes.length / 2];
        for (int i = 0, j = 0; i + 1 < pcmBytes.length; i += 2, j++) {
            short sample = (short) ((pcmBytes[i] & 0xFF) | ((pcmBytes[i + 1] & 0xFF) << 8));
            samples[j] = sample / 32768.0f;
        }
        return samples;
    }

    private String copyModelToTempFile() throws Exception {
        String modelPath = voiceProperties.getVad().getSileroModelPath();
        if (!StringUtils.hasText(modelPath)) {
            throw new IllegalStateException("voice.vad.silero-model-path is empty");
        }
        Path fsPath = Path.of(modelPath);
        if (Files.exists(fsPath)) {
            return fsPath.toAbsolutePath().toString();
        }
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(modelPath)) {
            if (in == null) {
                throw new IllegalStateException("model resource not found: " + modelPath);
            }
            Path temp = Files.createTempFile("silero_vad_", ".onnx");
            temp.toFile().deleteOnExit();
            Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
            return temp.toAbsolutePath().toString();
        }
    }
}
