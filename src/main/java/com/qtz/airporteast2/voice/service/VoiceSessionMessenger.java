package com.qtz.airporteast2.voice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.voice.service.model.ServerEventMessage;
import com.qtz.airporteast2.voice.service.model.VoiceSessionState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.Collections;
import java.util.Map;

@Component
public class VoiceSessionMessenger {

    private static final Logger log = LoggerFactory.getLogger(VoiceSessionMessenger.class);

    private final ObjectMapper objectMapper;

    public VoiceSessionMessenger(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void sendState(VoiceSessionRuntime runtime, long turnId, VoiceSessionState state) {
        sendEvent(runtime, "session.state", turnId, state.name(), Collections.emptyMap());
    }

    public void sendEvent(VoiceSessionRuntime runtime, String type, long turnId, String text, Map<String, Object> meta) {
        ServerEventMessage event = new ServerEventMessage(
                type,
                runtime.getSessionId(),
                turnId,
                runtime.getState().name(),
                text,
                System.currentTimeMillis(),
                meta
        );
        try {
            String json = objectMapper.writeValueAsString(event);
            sendText(runtime.getWebSocketSession(), json);
        } catch (Exception e) {
            log.debug("Failed to send event: {}", e.getMessage());
        }
    }

    public void sendAudio(VoiceSessionRuntime runtime, long turnId, byte[] audioChunk) {
        if (audioChunk == null || audioChunk.length == 0) {
            return;
        }
        WebSocketSession session = runtime.getWebSocketSession();
        if (session == null || !session.isOpen()) {
            return;
        }
        synchronized (session) {
            try {
                session.sendMessage(new BinaryMessage(audioChunk));
            } catch (IOException e) {
                sendEvent(runtime, "error", turnId, "send audio failed", Collections.emptyMap());
                throw new IllegalStateException("Send WebSocket binary failed", e);
            }
        }
    }

    private void sendText(WebSocketSession session, String text) throws IOException {
        if (session == null || !session.isOpen()) {
            return;
        }
        synchronized (session) {
            session.sendMessage(new TextMessage(text));
        }
    }
}
