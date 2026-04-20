package com.qtz.airporteast2.voice.service;

import com.qtz.airporteast2.voice.service.model.RagContext;
import reactor.core.publisher.Flux;

public interface LlmClient {

    Flux<String> streamReply(String userText, RagContext ragContext, String sessionId, long turnId);

    default Flux<String> streamReplyFast(String userText, RagContext ragContext, String sessionId, long turnId) {
        return streamReply(userText, ragContext, sessionId, turnId);
    }

    /**
     * 仅基于知识库内容生成最终回答（允许做句子润色/组织，但禁止补充知识库之外的新事实）。
     */
    default Flux<String> streamKbOnlyReply(String userText, String kbAnswerDraft, String sessionId, long turnId) {
        return streamReply(userText, RagContext.empty(), sessionId, turnId);
    }

    default Flux<String> streamKbOnlyReplyFast(String userText, String kbAnswerDraft, String sessionId, long turnId) {
        return streamKbOnlyReply(userText, kbAnswerDraft, sessionId, turnId);
    }

    boolean isAvailable();

    default void clearSession(String sessionId) {
    }

    default void clearAll() {
    }
}
