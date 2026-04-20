package com.qtz.airporteast2.alert.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.alert.mapper.AlertSmsLogMapper;
import com.qtz.airporteast2.alert.model.AlertPointStateRecord;
import com.qtz.airporteast2.alert.model.AlertSmsLogRecord;
import com.qtz.airporteast2.sms.config.SmsProperties;
import com.qtz.airporteast2.sms.model.SmsSendResult;
import com.qtz.airporteast2.sms.service.AliyunSmsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;

@Service
@ConditionalOnExpression(
        "'${alert.module.enabled:true}' == 'true' " +
                "and T(org.springframework.util.StringUtils).hasText('${alert.module.datasource.url:}')"
)
public class AlertNotificationService {

    private static final Logger log = LoggerFactory.getLogger(AlertNotificationService.class);

    private final ObjectProvider<AliyunSmsService> aliyunSmsServiceProvider;
    private final ObjectProvider<SmsProperties> smsPropertiesProvider;
    private final AlertSmsLogMapper alertSmsLogMapper;
    private final ObjectMapper objectMapper;
    private final Executor alertNotificationExecutor;

    public AlertNotificationService(ObjectProvider<AliyunSmsService> aliyunSmsServiceProvider,
                                    ObjectProvider<SmsProperties> smsPropertiesProvider,
                                    AlertSmsLogMapper alertSmsLogMapper,
                                    ObjectMapper objectMapper,
                                    @Qualifier("alertNotificationExecutor") Executor alertNotificationExecutor) {
        this.aliyunSmsServiceProvider = aliyunSmsServiceProvider;
        this.smsPropertiesProvider = smsPropertiesProvider;
        this.alertSmsLogMapper = alertSmsLogMapper;
        this.objectMapper = objectMapper;
        this.alertNotificationExecutor = alertNotificationExecutor;
    }

    public NotificationResult sendAlertNotifications(AlertPointStateRecord pointState, List<String> recipients) {
        if (recipients == null || recipients.isEmpty()) {
            return new NotificationResult(0, 0, true);
        }

        AliyunSmsService aliyunSmsService = aliyunSmsServiceProvider.getIfAvailable();
        String configuredTemplateCode = resolveConfiguredTemplateCode();
        Map<String, String> templateParams = buildTemplateParams(pointState);
        String templateParamsJson = writeTemplateParams(templateParams);
        LocalDateTime sentAt = LocalDateTime.now();

        List<CompletableFuture<NotificationResult>> futures = recipients.stream()
                .map(recipient -> CompletableFuture.supplyAsync(
                        () -> sendOneAlertNotification(
                                aliyunSmsService,
                                pointState,
                                recipient,
                                configuredTemplateCode,
                                templateParams,
                                templateParamsJson,
                                sentAt
                        ),
                        alertNotificationExecutor
                ))
                .toList();

        int successCount = 0;
        int failureCount = 0;
        boolean fullySuccessful = true;

        for (CompletableFuture<NotificationResult> future : futures) {
            try {
                NotificationResult result = future.join();
                successCount += result.successCount();
                failureCount += result.failureCount();
                fullySuccessful = fullySuccessful && result.fullySuccessful();
            } catch (CompletionException ex) {
                fullySuccessful = false;
                failureCount++;
                Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                log.warn("[alert-module] sms notification task failed. mpsId={}", pointState.getMpsId(), cause);
            }
        }

        return new NotificationResult(successCount, failureCount, fullySuccessful);
    }

    private NotificationResult sendOneAlertNotification(AliyunSmsService aliyunSmsService,
                                                        AlertPointStateRecord pointState,
                                                        String recipient,
                                                        String configuredTemplateCode,
                                                        Map<String, String> templateParams,
                                                        String templateParamsJson,
                                                        LocalDateTime sentAt) {
        AlertSmsLogRecord logRecord = buildLogRecord(pointState, recipient, configuredTemplateCode, templateParamsJson, sentAt);

        if (aliyunSmsService == null) {
            logRecord.setSendStatus("FAILED");
            logRecord.setResponseCode("SMS_DISABLED");
            logRecord.setResponseMessage("SMS module is disabled or unavailable");
            alertSmsLogMapper.insert(logRecord);
            return new NotificationResult(0, 1, false);
        }

        try {
            SmsSendResult result = aliyunSmsService.sendAlert(
                    recipient,
                    templateParams,
                    buildOutId(pointState, sentAt)
            );
            logRecord.setTemplateCode(result.getTemplateCode());
            logRecord.setSendStatus("SUCCESS");
            logRecord.setResponseCode(result.getCode());
            logRecord.setResponseMessage(result.getMessage());
            alertSmsLogMapper.insert(logRecord);
            return new NotificationResult(1, 0, true);
        } catch (Exception ex) {
            log.warn("[alert-module] sms send failed. mpsId={} phone={}", pointState.getMpsId(), recipient, ex);
            logRecord.setSendStatus("FAILED");
            logRecord.setResponseCode("SMS_SEND_FAILED");
            logRecord.setResponseMessage(ex.getMessage());
            alertSmsLogMapper.insert(logRecord);
            return new NotificationResult(0, 1, false);
        }
    }

    private AlertSmsLogRecord buildLogRecord(AlertPointStateRecord pointState,
                                             String recipient,
                                             String configuredTemplateCode,
                                             String templateParamsJson,
                                             LocalDateTime sentAt) {
        AlertSmsLogRecord logRecord = new AlertSmsLogRecord();
        logRecord.setMpsId(pointState.getMpsId());
        logRecord.setPointName(pointState.getPointName());
        logRecord.setPhoneNumber(recipient);
        logRecord.setAlertLevel(pointState.getAlertLevel());
        logRecord.setAlertLevelText(pointState.getAlertLevelText());
        logRecord.setTemplateCode(configuredTemplateCode);
        logRecord.setTemplateParamsJson(templateParamsJson);
        logRecord.setSentAt(sentAt);
        return logRecord;
    }

    private Map<String, String> buildTemplateParams(AlertPointStateRecord pointState) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("mpsName", defaultText(pointState.getPointName(), pointState.getMpsId()));
        params.put("alertLevel", defaultText(pointState.getAlertLevelText(), "--"));
        params.put("accValue", formatDecimal(firstNonNull(pointState.getAccValue(), pointState.getValueValue())));
        params.put("speed", formatDecimal(firstNonNull(pointState.getSpeedValue(), pointState.getDiffValue())));
        return params;
    }

    private String resolveConfiguredTemplateCode() {
        SmsProperties smsProperties = smsPropertiesProvider.getIfAvailable();
        if (smsProperties == null || smsProperties.getAliyun() == null) {
            return null;
        }
        return smsProperties.getAliyun().getAlertTemplateCode();
    }

    private String writeTemplateParams(Map<String, String> templateParams) {
        try {
            return objectMapper.writeValueAsString(templateParams);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize alert SMS template params", ex);
        }
    }

    private String buildOutId(AlertPointStateRecord pointState, LocalDateTime sentAt) {
        return "alert-" + defaultText(pointState.getMpsId(), "unknown") + "-" + sentAt.toString();
    }

    private BigDecimal firstNonNull(BigDecimal primary, BigDecimal fallback) {
        return primary != null ? primary : fallback;
    }

    private String formatDecimal(BigDecimal value) {
        if (value == null) {
            return "--";
        }
        return value.stripTrailingZeros().toPlainString();
    }

    private String defaultText(String value, String fallback) {
        return StringUtils.hasText(value) ? value : fallback;
    }

    public record NotificationResult(int successCount, int failureCount, boolean fullySuccessful) {
    }
}
