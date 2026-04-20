package com.qtz.airporteast2.voice.controller;

import com.qtz.airporteast2.voice.config.VoiceProperties;
import com.qtz.airporteast2.voice.service.model.VoiceHttpResponse;
import com.qtz.airporteast2.voice.service.model.VoicePipelineResult;
import com.qtz.airporteast2.voice.service.model.VoiceTextStreamChunk;
import com.qtz.airporteast2.voice.service.VoiceOrchestratorService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/voice/chat")
public class VoiceChatController {

    private final VoiceOrchestratorService voiceOrchestratorService;
    private final VoiceProperties voiceProperties;

    public VoiceChatController(VoiceOrchestratorService voiceOrchestratorService, VoiceProperties voiceProperties) {
        this.voiceOrchestratorService = voiceOrchestratorService;
        this.voiceProperties = voiceProperties;
    }

    @PostMapping
    public VoiceHttpResponse chat(@RequestBody VoiceTextRequest request) {
        return runPipeline(
                request.getMessage(),
                null,
                request.getEnableRag(),
                request.getIncludeAudio()
        );
    }

    @PostMapping(value = "/stream", produces = MediaType.APPLICATION_NDJSON_VALUE)
    public Flux<VoiceTextStreamChunk> stream(@RequestBody VoiceTextRequest request) {
        boolean rag = request.getEnableRag() == null || request.getEnableRag();
        return voiceOrchestratorService.streamTextPipeline(request.getMessage(), rag);
    }

    @PostMapping(value = "/pipeline", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public VoiceHttpResponse pipeline(@RequestParam(value = "message", required = false) String message,
                                      @RequestParam(value = "enableRag", defaultValue = "true") boolean enableRag,
                                      @RequestParam(value = "includeAudio", defaultValue = "true") boolean includeAudio,
                                      @RequestPart(value = "audio", required = false) MultipartFile audioFile) {
        return runPipeline(message, audioFile, enableRag, includeAudio);
    }

    @GetMapping("/pipeline/status")
    public Map<String, Object> status() {
        return voiceOrchestratorService.serviceStatus();
    }

    private VoiceHttpResponse runPipeline(String message,
                                          MultipartFile audioFile,
                                          Boolean enableRag,
                                          Boolean includeAudio) {
        VoiceHttpResponse response = new VoiceHttpResponse();
        try {
            byte[] audioBytes = audioFile == null ? new byte[0] : audioFile.getBytes();
            boolean rag = enableRag == null || enableRag;
            boolean withAudio = includeAudio == null || includeAudio;

            VoicePipelineResult result = voiceOrchestratorService
                    .runPipeline(audioBytes, message, rag, withAudio)
                    .block(Duration.ofSeconds(90));

            if (result == null) {
                response.setErrorMessage("pipeline execution returned empty result");
                return response;
            }

            response.setResponse(result.responseText());
            response.setReferences(result.references());
            response.setDuration(result.durationMs());
            if (result.audioPcm() != null && result.audioPcm().length > 0) {
                response.setAudioUrl(toWavDataUrl(result.audioPcm(), voiceProperties.getAudioSampleRate()));
            }
        } catch (Exception ex) {
            response.setErrorMessage(ex.getMessage());
            response.setResponse("抱歉，请求处理失败。");
            response.setReferences(List.of());
        }
        return response;
    }

    private String toWavDataUrl(byte[] pcm, int sampleRate) {
        byte[] wav = pcm16ToWav(pcm, sampleRate, 1, 16);
        return "data:audio/wav;base64," + Base64.getEncoder().encodeToString(wav);
    }

    private byte[] pcm16ToWav(byte[] pcm, int sampleRate, int channels, int bitsPerSample) {
        int byteRate = sampleRate * channels * bitsPerSample / 8;
        int blockAlign = channels * bitsPerSample / 8;

        ByteBuffer buffer = ByteBuffer.allocate(44 + pcm.length).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put("RIFF".getBytes());
        buffer.putInt(36 + pcm.length);
        buffer.put("WAVE".getBytes());
        buffer.put("fmt ".getBytes());
        buffer.putInt(16);
        buffer.putShort((short) 1);
        buffer.putShort((short) channels);
        buffer.putInt(sampleRate);
        buffer.putInt(byteRate);
        buffer.putShort((short) blockAlign);
        buffer.putShort((short) bitsPerSample);
        buffer.put("data".getBytes());
        buffer.putInt(pcm.length);
        buffer.put(pcm);
        return buffer.array();
    }

    public static class VoiceTextRequest {
        private String message;
        private Boolean enableRag = true;
        private Boolean includeAudio = false;

        public String getMessage() {
            return message;
        }

        public void setMessage(String message) {
            this.message = message;
        }

        public Boolean getEnableRag() {
            return enableRag;
        }

        public void setEnableRag(Boolean enableRag) {
            this.enableRag = enableRag;
        }

        public Boolean getIncludeAudio() {
            return includeAudio;
        }

        public void setIncludeAudio(Boolean includeAudio) {
            this.includeAudio = includeAudio;
        }
    }
}
