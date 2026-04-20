package com.qtz.airporteast2.voice.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
@EnableConfigurationProperties(VoiceProperties.class)
public class VoiceModuleConfig {

    @Bean
    public WebClient.Builder voiceWebClientBuilder() {
        return WebClient.builder();
    }
}
