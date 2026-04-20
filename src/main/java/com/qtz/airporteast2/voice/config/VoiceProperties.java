package com.qtz.airporteast2.voice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "voice")
public class VoiceProperties {

    private String websocketPath = "/ws/voice/realtime";
    private long partialIntervalMs = 500L;
    private int audioSampleRate = 16000;
    private int maxAudioBytes = 4 * 1024 * 1024;
    private boolean discardAudioDuringSpeaking = true;
    private long resumeListeningDelayMs = 200L;

    private Asr asr = new Asr();
    private Ollama ollama = new Ollama();
    private Tts tts = new Tts();
    private Rag rag = new Rag();
    private Structured structured = new Structured();
    private Vad vad = new Vad();
    private Security security = new Security();

    public String getWebsocketPath() {
        return websocketPath;
    }

    public void setWebsocketPath(String websocketPath) {
        this.websocketPath = websocketPath;
    }

    public long getPartialIntervalMs() {
        return partialIntervalMs;
    }

    public void setPartialIntervalMs(long partialIntervalMs) {
        this.partialIntervalMs = partialIntervalMs;
    }

    public int getAudioSampleRate() {
        return audioSampleRate;
    }

    public void setAudioSampleRate(int audioSampleRate) {
        this.audioSampleRate = audioSampleRate;
    }

    public int getMaxAudioBytes() {
        return maxAudioBytes;
    }

    public void setMaxAudioBytes(int maxAudioBytes) {
        this.maxAudioBytes = maxAudioBytes;
    }

    public boolean isDiscardAudioDuringSpeaking() {
        return discardAudioDuringSpeaking;
    }

    public void setDiscardAudioDuringSpeaking(boolean discardAudioDuringSpeaking) {
        this.discardAudioDuringSpeaking = discardAudioDuringSpeaking;
    }

    public long getResumeListeningDelayMs() {
        return resumeListeningDelayMs;
    }

    public void setResumeListeningDelayMs(long resumeListeningDelayMs) {
        this.resumeListeningDelayMs = resumeListeningDelayMs;
    }

    public Asr getAsr() {
        return asr;
    }

    public void setAsr(Asr asr) {
        this.asr = asr;
    }

    public Ollama getOllama() {
        return ollama;
    }

    public void setOllama(Ollama ollama) {
        this.ollama = ollama;
    }

    public Tts getTts() {
        return tts;
    }

    public void setTts(Tts tts) {
        this.tts = tts;
    }

    public Rag getRag() {
        return rag;
    }

    public void setRag(Rag rag) {
        this.rag = rag;
    }

    public Structured getStructured() {
        return structured;
    }

    public void setStructured(Structured structured) {
        this.structured = structured;
    }

    public Vad getVad() {
        return vad;
    }

    public void setVad(Vad vad) {
        this.vad = vad;
    }

    public Security getSecurity() {
        return security;
    }

    public void setSecurity(Security security) {
        this.security = security;
    }

    public static class Asr {
        private String baseUrl = "http://127.0.0.1:9001";
        private String partialPath = "/asr/partial";
        private String finalPath = "/asr/final";
        private long timeoutMs = 20000L;

        private boolean streamEnabled = true;
        private String streamUrl = "ws://127.0.0.1:9002/asr/ws";
        private long streamTimeoutMs = 20000L;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getPartialPath() {
            return partialPath;
        }

        public void setPartialPath(String partialPath) {
            this.partialPath = partialPath;
        }

        public String getFinalPath() {
            return finalPath;
        }

        public void setFinalPath(String finalPath) {
            this.finalPath = finalPath;
        }

        public long getTimeoutMs() {
            return timeoutMs;
        }

        public void setTimeoutMs(long timeoutMs) {
            this.timeoutMs = timeoutMs;
        }
    
        public boolean isStreamEnabled() {
            return streamEnabled;
        }

        public void setStreamEnabled(boolean streamEnabled) {
            this.streamEnabled = streamEnabled;
        }

        public String getStreamUrl() {
            return streamUrl;
        }

        public void setStreamUrl(String streamUrl) {
            this.streamUrl = streamUrl;
        }

        public long getStreamTimeoutMs() {
            return streamTimeoutMs;
        }

        public void setStreamTimeoutMs(long streamTimeoutMs) {
            this.streamTimeoutMs = streamTimeoutMs;
        }}

    public static class Ollama {
        private String baseUrl = "http://127.0.0.1:11434";
        private String generatePath = "/api/generate";
        private String embeddingsPath = "/api/embeddings";
        private String model = "gemma3:1b";
        private String realtimeModel = "";
        private double temperature = 0.2d;
        private long timeoutMs = 45000L;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getGeneratePath() {
            return generatePath;
        }

        public void setGeneratePath(String generatePath) {
            this.generatePath = generatePath;
        }

        public String getEmbeddingsPath() {
            return embeddingsPath;
        }

        public void setEmbeddingsPath(String embeddingsPath) {
            this.embeddingsPath = embeddingsPath;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public String getRealtimeModel() {
            return realtimeModel;
        }

        public void setRealtimeModel(String realtimeModel) {
            this.realtimeModel = realtimeModel;
        }

        public double getTemperature() {
            return temperature;
        }

        public void setTemperature(double temperature) {
            this.temperature = temperature;
        }

        public long getTimeoutMs() {
            return timeoutMs;
        }

        public void setTimeoutMs(long timeoutMs) {
            this.timeoutMs = timeoutMs;
        }
    }

    public static class Tts {
        private String baseUrl = "http://127.0.0.1:9102";
        private String streamPath = "/tts/stream";
        private long timeoutMs = 30000L;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getStreamPath() {
            return streamPath;
        }

        public void setStreamPath(String streamPath) {
            this.streamPath = streamPath;
        }

        public long getTimeoutMs() {
            return timeoutMs;
        }

        public void setTimeoutMs(long timeoutMs) {
            this.timeoutMs = timeoutMs;
        }
    }

    public static class Rag {
        private boolean enabled = true;
        /**
         * simple: in-memory snippets match
         * vector: pgvector similarity search
         */
        private String mode = "simple";
        /**
         * kb_only: 仅基于知识库内容作答（命中后交给 LLM 做句子润色/组织；未命中则提示未找到）
         * llm: 常规模式（RAG 作为参考信息注入 prompt）
         */
        private String answerPolicy = "llm";
        private int topK = 3;
        private int minScore = 1;
        private String knowledgeFile = "";
        private List<String> snippets = new ArrayList<>();

        // Vector RAG only
        private String docsPath = "";
        private String embeddingModel = "bge-m3";
        private int embeddingDimensions = 1024;
        private int chunkSize = 800;
        private int chunkOverlap = 120;
        private double minSimilarity = 0.45d;
        private boolean diversifyByDocument = true;
        private int maxPerDocument = 2;
        private int candidateMultiplier = 4;
        private int candidateMax = 20;
        private boolean llmRerankEnabled = false;
        private int llmRerankWindow = 12;
        private long llmRerankTimeoutMs = 2500L;
        private boolean autoIndex = false;
        private boolean watchEnabled = true;
        private long watchDebounceMs = 1200L;
        private boolean watchInitialIndex = true;
        private int fastPromptMaxChars = 600;
        private int promptMaxChars = 2400;
        private long highPrecisionTimeoutMs = 6000L;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getMode() {
            return mode;
        }

        public void setMode(String mode) {
            this.mode = mode;
        }

        public String getAnswerPolicy() {
            return answerPolicy;
        }

        public void setAnswerPolicy(String answerPolicy) {
            this.answerPolicy = answerPolicy;
        }

        public int getTopK() {
            return topK;
        }

        public void setTopK(int topK) {
            this.topK = topK;
        }

        public int getMinScore() {
            return minScore;
        }

        public void setMinScore(int minScore) {
            this.minScore = minScore;
        }

        public String getKnowledgeFile() {
            return knowledgeFile;
        }

        public void setKnowledgeFile(String knowledgeFile) {
            this.knowledgeFile = knowledgeFile;
        }

        public List<String> getSnippets() {
            return snippets;
        }

        public void setSnippets(List<String> snippets) {
            this.snippets = snippets;
        }

        public String getDocsPath() {
            return docsPath;
        }

        public void setDocsPath(String docsPath) {
            this.docsPath = docsPath;
        }

        public String getEmbeddingModel() {
            return embeddingModel;
        }

        public void setEmbeddingModel(String embeddingModel) {
            this.embeddingModel = embeddingModel;
        }

        public int getEmbeddingDimensions() {
            return embeddingDimensions;
        }

        public void setEmbeddingDimensions(int embeddingDimensions) {
            this.embeddingDimensions = embeddingDimensions;
        }

        public int getChunkSize() {
            return chunkSize;
        }

        public void setChunkSize(int chunkSize) {
            this.chunkSize = chunkSize;
        }

        public int getChunkOverlap() {
            return chunkOverlap;
        }

        public void setChunkOverlap(int chunkOverlap) {
            this.chunkOverlap = chunkOverlap;
        }

        public double getMinSimilarity() {
            return minSimilarity;
        }

        public void setMinSimilarity(double minSimilarity) {
            this.minSimilarity = minSimilarity;
        }

        public boolean isDiversifyByDocument() {
            return diversifyByDocument;
        }

        public void setDiversifyByDocument(boolean diversifyByDocument) {
            this.diversifyByDocument = diversifyByDocument;
        }

        public int getMaxPerDocument() {
            return maxPerDocument;
        }

        public void setMaxPerDocument(int maxPerDocument) {
            this.maxPerDocument = maxPerDocument;
        }

        public int getCandidateMultiplier() {
            return candidateMultiplier;
        }

        public void setCandidateMultiplier(int candidateMultiplier) {
            this.candidateMultiplier = candidateMultiplier;
        }

        public int getCandidateMax() {
            return candidateMax;
        }

        public void setCandidateMax(int candidateMax) {
            this.candidateMax = candidateMax;
        }

        public boolean isLlmRerankEnabled() {
            return llmRerankEnabled;
        }

        public void setLlmRerankEnabled(boolean llmRerankEnabled) {
            this.llmRerankEnabled = llmRerankEnabled;
        }

        public int getLlmRerankWindow() {
            return llmRerankWindow;
        }

        public void setLlmRerankWindow(int llmRerankWindow) {
            this.llmRerankWindow = llmRerankWindow;
        }

        public long getLlmRerankTimeoutMs() {
            return llmRerankTimeoutMs;
        }

        public void setLlmRerankTimeoutMs(long llmRerankTimeoutMs) {
            this.llmRerankTimeoutMs = llmRerankTimeoutMs;
        }

        public boolean isAutoIndex() {
            return autoIndex;
        }

        public void setAutoIndex(boolean autoIndex) {
            this.autoIndex = autoIndex;
        }

        public boolean isWatchEnabled() {
            return watchEnabled;
        }

        public void setWatchEnabled(boolean watchEnabled) {
            this.watchEnabled = watchEnabled;
        }

        public long getWatchDebounceMs() {
            return watchDebounceMs;
        }

        public void setWatchDebounceMs(long watchDebounceMs) {
            this.watchDebounceMs = watchDebounceMs;
        }

        public boolean isWatchInitialIndex() {
            return watchInitialIndex;
        }

        public void setWatchInitialIndex(boolean watchInitialIndex) {
            this.watchInitialIndex = watchInitialIndex;
        }

        public int getFastPromptMaxChars() {
            return fastPromptMaxChars;
        }

        public void setFastPromptMaxChars(int fastPromptMaxChars) {
            this.fastPromptMaxChars = fastPromptMaxChars;
        }

        public int getPromptMaxChars() {
            return promptMaxChars;
        }

        public void setPromptMaxChars(int promptMaxChars) {
            this.promptMaxChars = promptMaxChars;
        }

        public long getHighPrecisionTimeoutMs() {
            return highPrecisionTimeoutMs;
        }

        public void setHighPrecisionTimeoutMs(long highPrecisionTimeoutMs) {
            this.highPrecisionTimeoutMs = highPrecisionTimeoutMs;
        }
    }

    public static class Structured {
        private long timeoutMs = 300L;

        public long getTimeoutMs() {
            return timeoutMs;
        }

        public void setTimeoutMs(long timeoutMs) {
            this.timeoutMs = timeoutMs;
        }
    }

    public static class Vad {
        private boolean enabled = true;
        private String mode = "silero";
        private double energyThreshold = 0.012;
        private double sileroThreshold = 0.5d;
        private int windowMs = 32;
        private boolean fallbackToRms = true;
        private String sileroModelPath = "models/silero_vad.onnx";
        private long preSpeechBufferMs = 240L;
        private long speechStartConfirmMs = 160L;
        private long minSpeechMs = 280L;
        private long silenceMs = 600L;
        private int minFinalAudioBytes = 3200;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getMode() {
            return mode;
        }

        public void setMode(String mode) {
            this.mode = mode;
        }

        public double getEnergyThreshold() {
            return energyThreshold;
        }

        public void setEnergyThreshold(double energyThreshold) {
            this.energyThreshold = energyThreshold;
        }

        public double getSileroThreshold() {
            return sileroThreshold;
        }

        public void setSileroThreshold(double sileroThreshold) {
            this.sileroThreshold = sileroThreshold;
        }

        public int getWindowMs() {
            return windowMs;
        }

        public void setWindowMs(int windowMs) {
            this.windowMs = windowMs;
        }

        public boolean isFallbackToRms() {
            return fallbackToRms;
        }

        public void setFallbackToRms(boolean fallbackToRms) {
            this.fallbackToRms = fallbackToRms;
        }

        public String getSileroModelPath() {
            return sileroModelPath;
        }

        public void setSileroModelPath(String sileroModelPath) {
            this.sileroModelPath = sileroModelPath;
        }

        public long getPreSpeechBufferMs() {
            return preSpeechBufferMs;
        }

        public void setPreSpeechBufferMs(long preSpeechBufferMs) {
            this.preSpeechBufferMs = preSpeechBufferMs;
        }

        public long getSpeechStartConfirmMs() {
            return speechStartConfirmMs;
        }

        public void setSpeechStartConfirmMs(long speechStartConfirmMs) {
            this.speechStartConfirmMs = speechStartConfirmMs;
        }

        public long getMinSpeechMs() {
            return minSpeechMs;
        }

        public void setMinSpeechMs(long minSpeechMs) {
            this.minSpeechMs = minSpeechMs;
        }

        public long getSilenceMs() {
            return silenceMs;
        }

        public void setSilenceMs(long silenceMs) {
            this.silenceMs = silenceMs;
        }

        public int getMinFinalAudioBytes() {
            return minFinalAudioBytes;
        }

        public void setMinFinalAudioBytes(int minFinalAudioBytes) {
            this.minFinalAudioBytes = minFinalAudioBytes;
        }
    }

    public static class Security {
        private String jwtSecret = "";

        public String getJwtSecret() {
            return jwtSecret;
        }

        public void setJwtSecret(String jwtSecret) {
            this.jwtSecret = jwtSecret;
        }
    }
}
