package com.qtz.airporteast2.voice.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.voice.config.VoiceProperties;
import com.qtz.airporteast2.voice.service.LlmClient;
import com.qtz.airporteast2.voice.service.model.RagContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class OllamaLlmClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(OllamaLlmClient.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final String DEFAULT_REALTIME_MODEL = "qwen2.5:1.5b";

    private static final String FALLBACK_NOT_CONFIGURED = "抱歉，语音模型尚未配置。";
    private static final String FALLBACK_GENERATE_FAILED = "抱歉，生成回答失败。";
    private static final String FALLBACK_CONNECT_FAILED = "抱歉，语音模型服务暂时不可用。";
    private static final String FALLBACK_KB_MISS = "知识库未提供相关信息，请补充关键词。";
    private static final int FAST_KB_CONTEXT_MAX_CHARS = 360;
    private static final int FAST_KB_NUM_PREDICT = 32;
    private static final long HEALTH_CACHE_MS = 2000L;
    private static final Duration HEALTH_TIMEOUT = Duration.ofMillis(800);
    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA);
    private static final DateTimeFormatter WEEKDAY_FORMATTER =
            DateTimeFormatter.ofPattern("EEEE", Locale.CHINA);

    private final VoiceProperties voiceProperties;
    private final WebClient webClient;
    private final ConcurrentMap<String, List<Integer>> sessionContext = new ConcurrentHashMap<>();
    private final AtomicLong lastHealthCheckedAt = new AtomicLong(0L);
    private volatile boolean lastHealthOk = false;

    public OllamaLlmClient(VoiceProperties voiceProperties, WebClient.Builder webClientBuilder) {
        this.voiceProperties = voiceProperties;
        this.webClient = webClientBuilder.build();
    }

    @Override
    public Flux<String> streamReply(String userText, RagContext ragContext, String sessionId, long turnId) {
        if (!remoteEnabled()) {
            return splitByChar(FALLBACK_NOT_CONFIGURED, 8);
        }

        boolean memoryEnabled = isSessionMemoryEnabled(sessionId);
        List<Integer> previousContext = memoryEnabled ? sessionContext.get(sessionId) : null;
        boolean hasContext = previousContext != null && !previousContext.isEmpty();

        String prompt = buildPrompt(userText, ragContext, hasContext);
        String generateUrl = buildGenerateUrl();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", resolveModel(sessionId));
        body.put("prompt", prompt);
        body.put("stream", true);
        body.put("options", Map.of("temperature", voiceProperties.getOllama().getTemperature()));
        if (hasContext) {
            body.put("context", previousContext);
        }

        AtomicReference<List<Integer>> contextFromResponse = new AtomicReference<>(null);

        return streamNdjson(generateUrl, body)
                .doOnNext(json -> {
                    List<Integer> ctx = parseContext(json);
                    if (ctx != null && !ctx.isEmpty()) {
                        contextFromResponse.set(ctx);
                    }
                })
                .map(json -> json.path("response").asText(""))
                .filter(StringUtils::hasText)
                .timeout(Duration.ofMillis(voiceProperties.getOllama().getTimeoutMs()))
                .doFinally(signalType -> {
                    if (!memoryEnabled) {
                        return;
                    }
                    List<Integer> ctx = contextFromResponse.get();
                    if (ctx != null && !ctx.isEmpty()) {
                        sessionContext.put(sessionId, ctx);
                    }
                })
                .onErrorResume(ex -> {
                    log.warn("Ollama stream failed, fallback to non-stream. sessionId={}, turnId={}, model={}, url={}, error={}",
                            sessionId,
                            turnId,
                            resolveModel(sessionId),
                            generateUrl,
                            ex.getMessage());
                    return generateOnce(prompt, sessionId, memoryEnabled, hasContext ? previousContext : null)
                            .flatMapMany(reply -> splitByChar(reply, 0));
                });
    }

    @Override
    public Flux<String> streamReplyFast(String userText, RagContext ragContext, String sessionId, long turnId) {
        if (!remoteEnabled()) {
            return splitByChar(FALLBACK_NOT_CONFIGURED, 8);
        }

        String prompt = buildFastPrompt(userText, ragContext);
        String generateUrl = buildGenerateUrl();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", resolveModel(sessionId));
        body.put("prompt", prompt);
        body.put("stream", true);
        body.put("options", Map.of(
                "temperature", 0.1d,
                "num_predict", 48
        ));

        return streamNdjson(generateUrl, body)
                .map(json -> json.path("response").asText(""))
                .filter(StringUtils::hasText)
                .timeout(Duration.ofMillis(voiceProperties.getOllama().getTimeoutMs()))
                .onErrorResume(ex -> {
                    log.warn("Ollama fast stream failed, fallback to standard stream. sessionId={}, turnId={}, model={}, url={}, error={}",
                            sessionId,
                            turnId,
                            resolveModel(sessionId),
                            generateUrl,
                            ex.getMessage());
                    return streamReply(userText, ragContext, sessionId, turnId);
                });
    }

    @Override
    public Flux<String> streamKbOnlyReply(String userText, String kbAnswerDraft, String sessionId, long turnId) {
        if (!remoteEnabled()) {
            return splitByChar(FALLBACK_NOT_CONFIGURED, 8);
        }
        if (!StringUtils.hasText(kbAnswerDraft)) {
            return splitByChar(FALLBACK_KB_MISS, 0);
        }

        String prompt = buildKbOnlyPrompt(userText, kbAnswerDraft);
        String generateUrl = buildGenerateUrl();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", resolveModel(sessionId));
        body.put("prompt", prompt);
        body.put("stream", true);
        body.put("options", Map.of("temperature", 0.0d));

        return streamNdjson(generateUrl, body)
                .map(json -> json.path("response").asText(""))
                .filter(StringUtils::hasText)
                .timeout(Duration.ofMillis(voiceProperties.getOllama().getTimeoutMs()))
                .onErrorResume(ex -> {
                    log.warn("Ollama kb_only stream failed, fallback to non-stream. sessionId={}, turnId={}, model={}, url={}, error={}",
                            sessionId,
                            turnId,
                            resolveModel(sessionId),
                            generateUrl,
                            ex.getMessage());
                    return generateOnceKbOnly(prompt).flatMapMany(reply -> splitByChar(reply, 0));
                });
    }

    @Override
    public Flux<String> streamKbOnlyReplyFast(String userText, String kbAnswerDraft, String sessionId, long turnId) {
        if (!remoteEnabled()) {
            return splitByChar(FALLBACK_NOT_CONFIGURED, 8);
        }
        if (!StringUtils.hasText(kbAnswerDraft)) {
            return splitByChar(FALLBACK_KB_MISS, 0);
        }

        String prompt = buildKbOnlyFastPrompt(userText, kbAnswerDraft);
        String generateUrl = buildGenerateUrl();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", resolveModel(sessionId));
        body.put("prompt", prompt);
        body.put("stream", true);
        body.put("options", Map.of(
                "temperature", 0.0d,
                "num_predict", FAST_KB_NUM_PREDICT
        ));

        return streamNdjson(generateUrl, body)
                .map(json -> json.path("response").asText(""))
                .filter(StringUtils::hasText)
                .timeout(Duration.ofMillis(voiceProperties.getOllama().getTimeoutMs()))
                .onErrorResume(ex -> {
                    log.warn("Ollama fast kb_only stream failed, fallback to standard kb_only. sessionId={}, turnId={}, model={}, url={}, error={}",
                            sessionId,
                            turnId,
                            resolveModel(sessionId),
                            generateUrl,
                            ex.getMessage());
                    return streamKbOnlyReply(userText, kbAnswerDraft, sessionId, turnId);
                });
    }

    @Override
    public boolean isAvailable() {
        if (!remoteEnabled()) {
            return false;
        }

        long now = System.currentTimeMillis();
        long last = lastHealthCheckedAt.get();
        if (now - last < HEALTH_CACHE_MS) {
            return lastHealthOk;
        }
        if (!lastHealthCheckedAt.compareAndSet(last, now)) {
            return lastHealthOk;
        }

        boolean ok;
        try {
            ok = Boolean.TRUE.equals(checkHealth().block(HEALTH_TIMEOUT.plusMillis(200)));
        } catch (Exception ignored) {
            ok = false;
        }

        lastHealthOk = ok;
        return ok;
    }

    @Override
    public void clearSession(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return;
        }
        sessionContext.remove(sessionId);
    }

    @Override
    public void clearAll() {
        sessionContext.clear();
    }

    private Mono<String> generateOnceKbOnly(String prompt) {
        String generateUrl = buildGenerateUrl();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", voiceProperties.getOllama().getModel());
        body.put("prompt", prompt);
        body.put("stream", false);
        body.put("options", Map.of("temperature", 0.0d));

        return webClient.post()
                .uri(generateUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .map(json -> json.path("response").asText(FALLBACK_GENERATE_FAILED))
                .timeout(Duration.ofMillis(voiceProperties.getOllama().getTimeoutMs()))
                .onErrorResume(ex -> {
                    log.warn("Ollama kb_only non-stream request failed. model={}, url={}, error={}",
                            voiceProperties.getOllama().getModel(),
                            generateUrl,
                            ex.getMessage());
                    return Mono.just(FALLBACK_CONNECT_FAILED);
                });
    }

    private Mono<String> generateOnce(String prompt, String sessionId, boolean memoryEnabled, List<Integer> previousContext) {
        String generateUrl = buildGenerateUrl();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", resolveModel(sessionId));
        body.put("prompt", prompt);
        body.put("stream", false);
        body.put("options", Map.of("temperature", voiceProperties.getOllama().getTemperature()));
        if (memoryEnabled && previousContext != null && !previousContext.isEmpty()) {
            body.put("context", previousContext);
        }

        return webClient.post()
                .uri(generateUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .map(json -> {
                    if (memoryEnabled) {
                        List<Integer> ctx = parseContext(json);
                        if (ctx != null && !ctx.isEmpty()) {
                            sessionContext.put(sessionId, ctx);
                        }
                    }
                    return json.path("response").asText(FALLBACK_GENERATE_FAILED);
                })
                .timeout(Duration.ofMillis(voiceProperties.getOllama().getTimeoutMs()))
                .onErrorResume(ex -> {
                    log.warn("Ollama non-stream request failed. model={}, url={}, error={}",
                            voiceProperties.getOllama().getModel(),
                            generateUrl,
                            ex.getMessage());
                    return Mono.just(FALLBACK_CONNECT_FAILED);
                });
    }

    private Mono<Boolean> checkHealth() {
        String healthUrl = buildTagsUrl();

        return webClient.get()
                .uri(healthUrl)
                .accept(MediaType.APPLICATION_JSON)
                .exchangeToMono(resp -> Mono.just(resp.statusCode().is2xxSuccessful()))
                .timeout(HEALTH_TIMEOUT)
                .onErrorReturn(false);
    }

    private Flux<JsonNode> streamNdjson(String url, Map<String, Object> body) {
        AtomicReference<StringBuilder> pending = new AtomicReference<>(new StringBuilder());
        return webClient.post()
                .uri(url)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_NDJSON, MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToFlux(DataBuffer.class)
                .map(this::toUtf8)
                .<String>handle((chunk, sink) -> emitNdjsonLines(chunk, pending.get(), sink))
                .concatWith(Mono.defer(() -> {
                    String tail = pending.get().toString().trim();
                    return StringUtils.hasText(tail) ? Mono.just(tail) : Mono.<String>empty();
                }))
                .map(this::parseJsonLine)
                .filter(Objects::nonNull);
    }

    private String toUtf8(DataBuffer dataBuffer) {
        byte[] bytes = new byte[dataBuffer.readableByteCount()];
        dataBuffer.read(bytes);
        DataBufferUtils.release(dataBuffer);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private void emitNdjsonLines(String chunk, StringBuilder pending, reactor.core.publisher.SynchronousSink<String> sink) {
        pending.append(chunk);
        int lineBreak;
        while ((lineBreak = pending.indexOf("\n")) >= 0) {
            String line = pending.substring(0, lineBreak).trim();
            pending.delete(0, lineBreak + 1);
            if (StringUtils.hasText(line)) {
                sink.next(line);
            }
        }
    }

    private JsonNode parseJsonLine(String line) {
        try {
            return OBJECT_MAPPER.readTree(line);
        } catch (Exception ex) {
            log.debug("Skip malformed Ollama NDJSON line. error={}", ex.getMessage());
            return null;
        }
    }

    private Flux<String> splitByChar(String text, long delayMs) {
        List<String> chars = text.chars()
                .mapToObj(c -> String.valueOf((char) c))
                .toList();

        if (delayMs <= 0) {
            return Flux.fromIterable(chars);
        }
        return Flux.fromIterable(chars).delayElements(Duration.ofMillis(delayMs));
    }

    private static String currentDateContext() {
        LocalDate now = LocalDate.now();
        String date = now.format(DATE_FORMATTER);
        String weekday = now.format(WEEKDAY_FORMATTER);
        return "当前日期：" + date + "，" + weekday + "。";
    }

    private String buildPrompt(String userText, RagContext ragContext, boolean hasContext) {
        boolean ragHit = ragContext != null
                && ragContext.hit()
                && StringUtils.hasText(ragContext.promptContext());
        String dateContext = currentDateContext();
        String safeUserText = userText == null ? "" : userText.trim();
        StringBuilder builder = new StringBuilder(2048);
        if (!hasContext) {
            builder.append("你是通用中文语音助手。\n");
            builder.append(dateContext).append('\n');
            builder.append("要求：只用中文回答；不要拼音；不要英文；不要翻译；不要自我介绍；不要寒暄开场。\n");
            builder.append("直接回答用户问题，不要重复用户原话。若信息不足，最多先问 1 个最关键的澄清问题。\n");
            builder.append("输出格式：只输出正文，不要 Markdown 标题、列表前缀或括号解释。\n");
        } else {
            builder.append("继续对话。只用中文直接回答，不要重复问题。\n");
        }

        if (ragHit) {
            builder.append("事实约束：涉及时间、价格、电话、地址、政策、流程等事实内容时，只能使用参考信息中明确出现的内容。\n");
            builder.append("如果用户追问了参考信息中没有的事实细节，请明确说明“当前参考信息未提供该细节”，并给出一个澄清问题。\n");
            builder.append("参考信息（优先使用）：\n");
            builder.append(trimKnowledgeContext(
                    ragContext.promptContext(),
                    voiceProperties.getRag().getPromptMaxChars()
            )).append('\n');
        } else {
            builder.append("当前没有可用的知识库参考。\n");
            builder.append("此时不要给出看似精确但无依据的数字、时间、电话、地址或政策条款。\n");
            builder.append("如果问题需要精确信息，请先说明不确定，并引导用户补充上下文或关键词。\n");
        }

        builder.append("用户问题：").append(safeUserText).append('\n');
        builder.append("答案：");
        return builder.toString();
    }

    private String buildFastPrompt(String userText, RagContext ragContext) {
        boolean ragHit = ragContext != null
                && ragContext.hit()
                && StringUtils.hasText(ragContext.promptContext());
        StringBuilder builder = new StringBuilder(768);
        builder.append("只用中文直接回答，最多两句，每句尽量简短，不要寒暄，不要列表，不要重复问题。").append('\n');
        builder.append(currentDateContext()).append('\n');
        if (ragHit) {
            builder.append("优先依据参考内容回答；如果参考内容不足，直接说明不确定。").append('\n');
            builder.append("参考：")
                    .append(compactFastKnowledgeContext(
                            ragContext.promptContext(),
                            voiceProperties.getRag().getFastPromptMaxChars()))
                    .append('\n');
        }
        builder.append("问题：").append(userText == null ? "" : userText.trim()).append('\n');
        builder.append("回答：");
        return builder.toString();
    }

    private String buildKbOnlyPrompt(String userText, String kbAnswerDraft) {
        StringBuilder builder = new StringBuilder(2048);
        builder.append("你是中文编辑与问答助手。你的任务是：仅基于“知识库内容”回答用户问题，并对语句进行润色，使其简洁、通顺、口语化。\n");
        builder.append(currentDateContext()).append('\n');
        builder.append("硬性要求：\n");
        builder.append("1) 只能使用知识库内容中的信息回答，禁止编造、补充、推测或外推。\n");
        builder.append("2) 不要输出 Markdown 标题、列表前缀，不要自我介绍，只输出正文。\n");
        builder.append("3) 只回答与用户问题直接相关的内容，不要整段照搬知识库。\n");
        builder.append("4) 所有数字、时间、地点、机构名、航站楼或线路名等专有名词必须原样保留。\n");
        builder.append("5) 如果用户要求“简短”“一句话”“两句话”，必须严格控制篇幅。\n");
        builder.append(resolveLengthHint(userText));
        builder.append("如果知识库内容不足以回答，输出：").append(FALLBACK_KB_MISS).append('\n');
        builder.append("特别规则：如果用户问“介绍你自己”或“你是谁”，你应回答你是“机场知识库问答助手”，不要把自己说成机场本体。\n");
        builder.append("用户问题：").append(userText == null ? "" : userText.trim()).append('\n');
        builder.append("知识库内容：\n").append(kbAnswerDraft.trim()).append('\n');
        builder.append("答案：");
        return builder.toString();
    }

    private String buildKbOnlyFastPrompt(String userText, String kbAnswerDraft) {
        StringBuilder builder = new StringBuilder(768);
        builder.append("只用中文回答，只补充与问题直接相关的一句事实，不要重复前面的回答，不要解释，不要列表。").append('\n');
        builder.append(currentDateContext()).append('\n');
        builder.append("只能使用参考内容里的事实；如果参考内容不足，直接输出：").append(FALLBACK_KB_MISS).append('\n');
        builder.append("长度要求：只用 1 句话，尽量不超过 50 个汉字。").append('\n');
        builder.append("问题：").append(userText == null ? "" : userText.trim()).append('\n');
        builder.append("参考：")
                .append(compactFastKnowledgeContext(kbAnswerDraft, FAST_KB_CONTEXT_MAX_CHARS))
                .append('\n');
        builder.append("回答：");
        return builder.toString();
    }

    private String resolveLengthHint(String userText) {
        if (!StringUtils.hasText(userText)) {
            return "长度要求：默认不超过 8 句。\n";
        }
        String q = userText.trim();
        if (q.contains("一句话")) {
            return "长度要求：只用 1 句话，最多 40 个汉字。\n";
        }
        if (q.contains("两句话")) {
            return "长度要求：只用 2 句话，最多 80 个汉字。\n";
        }
        if (q.contains("三句话")) {
            return "长度要求：只用 3 句话，最多 120 个汉字。\n";
        }
        if (q.contains("简短") || q.contains("简要") || q.contains("概括") || q.contains("简单介绍")) {
            return "长度要求：不超过 3 句话，最多 120 个汉字。\n";
        }
        return "长度要求：默认不超过 8 句。\n";
    }

    private String buildGenerateUrl() {
        String base = trimTrailingSlash(voiceProperties.getOllama().getBaseUrl());
        String path = ensureLeadingSlash(voiceProperties.getOllama().getGeneratePath());

        if (base.endsWith("/api") && path.startsWith("/api/")) {
            path = path.substring(4);
        }

        return base + path;
    }

    private String buildTagsUrl() {
        String base = trimTrailingSlash(voiceProperties.getOllama().getBaseUrl());
        return base + "/api/tags";
    }

    private boolean remoteEnabled() {
        return StringUtils.hasText(voiceProperties.getOllama().getBaseUrl())
                && StringUtils.hasText(voiceProperties.getOllama().getModel());
    }

    private boolean isSessionMemoryEnabled(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return false;
        }
        return !"rest".equalsIgnoreCase(sessionId.trim());
    }

    private String resolveModel(String sessionId) {
        if (isSessionMemoryEnabled(sessionId)) {
            if (StringUtils.hasText(voiceProperties.getOllama().getRealtimeModel())) {
                return voiceProperties.getOllama().getRealtimeModel().trim();
            }
            return DEFAULT_REALTIME_MODEL;
        }
        return voiceProperties.getOllama().getModel();
    }

    private List<Integer> parseContext(JsonNode json) {
        if (json == null) {
            return null;
        }
        JsonNode context = json.path("context");
        if (!context.isArray() || context.isEmpty()) {
            return null;
        }
        List<Integer> out = new ArrayList<>(context.size());
        for (JsonNode node : context) {
            out.add(node.asInt());
        }
        return Collections.unmodifiableList(out);
    }

    private String trimTrailingSlash(String value) {
        if (value == null) {
            return "";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private String ensureLeadingSlash(String value) {
        if (!StringUtils.hasText(value)) {
            return "/api/generate";
        }
        return value.startsWith("/") ? value : "/" + value;
    }

    private String compactFastKnowledgeContext(String text, int maxChars) {
        if (!StringUtils.hasText(text)) {
            return "";
        }

        List<String> lines = text.replace("\r", "")
                .lines()
                .map(this::stripReferencePrefix)
                .map(line -> line.replaceAll("\\s+", " ").trim())
                .filter(StringUtils::hasText)
                .distinct()
                .toList();

        StringBuilder out = new StringBuilder(Math.max(0, maxChars));
        for (String line : lines) {
            if (maxChars > 0 && out.length() >= maxChars) {
                break;
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            int remaining = maxChars <= 0 ? Integer.MAX_VALUE : maxChars - out.length();
            if (line.length() > remaining) {
                out.append(line, 0, Math.max(0, remaining));
                break;
            }
            out.append(line);
        }
        return out.toString().trim();
    }

    private String stripReferencePrefix(String line) {
        if (!StringUtils.hasText(line)) {
            return "";
        }
        String compact = line.trim();
        compact = compact.replaceFirst("^\\d+\\.\\s*", "");
        compact = compact.replaceFirst("^\\[[^\\]]*]\\s*", "");
        compact = compact.replaceFirst("^\\([^)]*\\)\\s*", "");
        return compact.trim();
    }

    private String trimKnowledgeContext(String text, int maxChars) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String normalized = text.replace("\r", "")
                .replaceAll("[\\t ]+", " ")
                .trim();
        if (maxChars <= 0 || normalized.length() <= maxChars) {
            return normalized;
        }
        return normalized.substring(0, Math.max(0, maxChars));
    }
}
