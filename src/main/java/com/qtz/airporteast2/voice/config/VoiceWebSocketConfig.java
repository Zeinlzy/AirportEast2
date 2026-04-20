package com.qtz.airporteast2.voice.config;

import com.qtz.airporteast2.voice.ws.VoiceWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class VoiceWebSocketConfig implements WebSocketConfigurer {

    private final VoiceWebSocketHandler voiceWebSocketHandler;
    private final VoiceProperties voiceProperties;

    public VoiceWebSocketConfig(VoiceWebSocketHandler voiceWebSocketHandler, VoiceProperties voiceProperties) {
        this.voiceWebSocketHandler = voiceWebSocketHandler;
        this.voiceProperties = voiceProperties;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(voiceWebSocketHandler, voiceProperties.getWebsocketPath())
                .setAllowedOriginPatterns("*");
    }
}
