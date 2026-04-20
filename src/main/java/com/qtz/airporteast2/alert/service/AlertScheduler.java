package com.qtz.airporteast2.alert.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "alert.module.enabled", havingValue = "true")
public class AlertScheduler {

    private final AlertPollingService alertPollingService;

    public AlertScheduler(AlertPollingService alertPollingService) {
        this.alertPollingService = alertPollingService;
    }

    @Scheduled(
            fixedDelayString = "${alert.module.scheduler.fixed-delay-ms:43200000}",
            initialDelayString = "${alert.module.scheduler.initial-delay-ms:10000}"
    )
    public void pollAlerts() {
        alertPollingService.executeScheduledPoll();
    }
}
