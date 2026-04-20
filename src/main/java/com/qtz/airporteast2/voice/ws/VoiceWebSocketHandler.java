package com.qtz.airporteast2.voice.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.voice.service.model.ClientControlMessage;
import com.qtz.airporteast2.voice.service.VoiceOrchestratorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

@Component
public class VoiceWebSocketHandler extends BinaryWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(VoiceWebSocketHandler.class);

    private final VoiceOrchestratorService voiceOrchestratorService;
    private final ObjectMapper objectMapper;

    public VoiceWebSocketHandler(VoiceOrchestratorService voiceOrchestratorService, ObjectMapper objectMapper) {
        this.voiceOrchestratorService = voiceOrchestratorService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        voiceOrchestratorService.registerSession(session);
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        byte[] payload = new byte[message.getPayloadLength()];
        message.getPayload().get(payload);
        voiceOrchestratorService.handleAudioFrame(session.getId(), payload);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            ClientControlMessage control = objectMapper.readValue(message.getPayload(), ClientControlMessage.class);
            voiceOrchestratorService.handleControl(session.getId(), control);
        } catch (Exception ex) {
            log.warn("Invalid control message. sessionId={}, payload={}, error={}", session.getId(), message.getPayload(), ex.getMessage());
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.warn("WebSocket transport error. sessionId={}, error={}", session.getId(), exception.getMessage());
        voiceOrchestratorService.removeSession(session.getId());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        voiceOrchestratorService.removeSession(session.getId());
    }
}
