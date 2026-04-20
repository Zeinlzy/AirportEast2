package com.qtz.airporteast2.data.config;

import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerUiConfig {

    @Bean
    @ConditionalOnProperty(name = "data.module.enabled", havingValue = "true")
    public GroupedOpenApi dataApi() {
        return GroupedOpenApi.builder()
                .group("data")
                .packagesToScan("com.qtz.airporteast2.data.controller")
                .pathsToMatch("/api/data/**")
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "sms.enabled", havingValue = "true")
    public GroupedOpenApi smsApi() {
        return GroupedOpenApi.builder()
                .group("sms")
                .packagesToScan("com.qtz.airporteast2.sms.controller")
                .pathsToMatch("/api/internal/sms/**")
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "alert.module.enabled", havingValue = "true")
    public GroupedOpenApi alertApi() {
        return GroupedOpenApi.builder()
                .group("alert")
                .packagesToScan("com.qtz.airporteast2.alert.controller")
                .pathsToMatch("/api/alert/**")
                .build();
    }
}
