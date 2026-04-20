package com.qtz.airporteast2.alert.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.alert.config.AlertModuleProperties;
import com.qtz.airporteast2.alert.mapper.AlertPointStateMapper;
import com.qtz.airporteast2.alert.mapper.AlertPollLogMapper;
import com.qtz.airporteast2.alert.model.AlertLevel;
import com.qtz.airporteast2.alert.model.AlertMeasurementPoint;
import com.qtz.airporteast2.alert.model.AlertMonitorConfigRecord;
import com.qtz.airporteast2.alert.model.AlertPointStateRecord;
import com.qtz.airporteast2.alert.model.AlertPollExecutionResult;
import com.qtz.airporteast2.alert.model.AlertPollLogRecord;
import com.qtz.airporteast2.alert.model.AlertTelemetrySnapshot;
import com.qtz.airporteast2.alert.model.AlertThirdPartyProject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@ConditionalOnExpression(
        "'${alert.module.enabled:true}' == 'true' " +
                "and T(org.springframework.util.StringUtils).hasText('${alert.module.datasource.url:}')"
)
public class AlertPollingService {

    private static final Logger log = LoggerFactory.getLogger(AlertPollingService.class);

    private final AlertMonitorConfigService alertMonitorConfigService;
    private final AlertOutsideWebApiClient alertOutsideWebApiClient;
    private final AlertPointStateMapper alertPointStateMapper;
    private final AlertPollLogMapper alertPollLogMapper;
    private final AlertNotificationService alertNotificationService;
    private final ObjectMapper objectMapper;
    private final AlertModuleProperties alertModuleProperties;

    public AlertPollingService(AlertMonitorConfigService alertMonitorConfigService,
                               AlertOutsideWebApiClient alertOutsideWebApiClient,
                               AlertPointStateMapper alertPointStateMapper,
                               AlertPollLogMapper alertPollLogMapper,
                               AlertNotificationService alertNotificationService,
                               ObjectMapper objectMapper,
                               AlertModuleProperties alertModuleProperties) {
        this.alertMonitorConfigService = alertMonitorConfigService;
        this.alertOutsideWebApiClient = alertOutsideWebApiClient;
        this.alertPointStateMapper = alertPointStateMapper;
        this.alertPollLogMapper = alertPollLogMapper;
        this.alertNotificationService = alertNotificationService;
        this.objectMapper = objectMapper;
        this.alertModuleProperties = alertModuleProperties;
    }

    public void executeScheduledPoll() {
        LocalDateTime startedAt = LocalDateTime.now();
        AlertPollLogRecord pollLog = new AlertPollLogRecord();
        pollLog.setStartedAt(startedAt);

        try {
            AlertMonitorConfigRecord config = alertMonitorConfigService.findCurrentRecord();
            if (config == null || !config.isEnabled()) {
                pollLog.setStatus("SKIPPED");
                pollLog.setErrorMessage(config == null ? "Alert config not found" : "Alert config disabled");
                savePollLog(pollLog);
                return;
            }

            List<String> recipients = alertMonitorConfigService.readRecipients(config.getRecipientsJson());
            AlertOutsideWebApiClient.AlertSession session = alertOutsideWebApiClient.openSession();
            AlertThirdPartyProject project = alertOutsideWebApiClient.fetchProject(session, AlertMonitorConfigService.FIXED_PROJECT_ID);
            List<AlertMeasurementPoint> points = alertOutsideWebApiClient.fetchMeasurementPoints(session, project);
            Map<String, AlertTelemetrySnapshot> telemetryMap = alertOutsideWebApiClient.fetchTelemetryMap(session, points);

            pollLog.setProjectId(project.projectId());
            pollLog.setProjectName(resolveProjectName(config.getProjectName(), project.projectName()));

            AlertPollExecutionResult result = processPoints(session, project, points, telemetryMap, recipients);
            pollLog.setPointCount(result.pointCount());
            pollLog.setAbnormalCount(result.abnormalCount());
            pollLog.setSmsSuccessCount(result.smsSuccessCount());
            pollLog.setSmsFailureCount(result.smsFailureCount());
            pollLog.setStatus(result.status());
            pollLog.setErrorMessage(result.errorMessage());
            savePollLog(pollLog);
        } catch (Exception ex) {
            log.error("[alert-module] scheduled poll failed", ex);
            pollLog.setStatus("FAILED");
            pollLog.setErrorMessage(ex.getMessage());
            savePollLog(pollLog);
        }
    }

    private AlertPollExecutionResult processPoints(AlertOutsideWebApiClient.AlertSession session,
                                                   AlertThirdPartyProject project,
                                                   List<AlertMeasurementPoint> points,
                                                   Map<String, AlertTelemetrySnapshot> telemetryMap,
                                                   List<String> recipients) {
        int abnormalCount = 0;
        int smsSuccessCount = 0;
        int smsFailureCount = 0;
        List<String> errors = new ArrayList<>();

        for (AlertMeasurementPoint point : points) {
            try {
                AlertOutsideWebApiClient.AlertLevelPayload alertPayload =
                        alertOutsideWebApiClient.fetchAlertLevel(session, point.mpsId());
                AlertTelemetrySnapshot telemetrySnapshot = telemetryMap.get(point.mpsId());
                AlertPointStateRecord existing = alertPointStateMapper.findByMpsId(point.mpsId());
                AlertPointStateRecord current = buildState(project, point, telemetrySnapshot, alertPayload.rawPayload(), alertPayload.alertLevel(), existing);

                if (current.isAbnormal()) {
                    abnormalCount++;
                    if (shouldNotify(existing, current)) {
                        AlertNotificationService.NotificationResult notificationResult =
                                alertNotificationService.sendAlertNotifications(current, recipients);
                        smsSuccessCount += notificationResult.successCount();
                        smsFailureCount += notificationResult.failureCount();
                        if (notificationResult.fullySuccessful()) {
                            current.setLastNotifiedLevel(current.getAlertLevel());
                            current.setLastNotifiedAt(LocalDateTime.now());
                        }
                    }
                } else {
                    current.setLastNotifiedLevel(null);
                    current.setLastNotifiedAt(existing == null ? null : existing.getLastNotifiedAt());
                }

                alertPointStateMapper.upsert(current);
            } catch (Exception ex) {
                errors.add(point.mpsId() + ": " + ex.getMessage());
                log.warn("[alert-module] point processing failed. mpsId={}", point.mpsId(), ex);
            }
        }

        String status = errors.isEmpty() ? "SUCCESS" : "PARTIAL_SUCCESS";
        String errorMessage = errors.isEmpty() ? null : String.join(" | ", errors.stream().limit(10).toList());
        return new AlertPollExecutionResult(points.size(), abnormalCount, smsSuccessCount, smsFailureCount, status, errorMessage);
    }

    private AlertPointStateRecord buildState(AlertThirdPartyProject project,
                                             AlertMeasurementPoint point,
                                             AlertTelemetrySnapshot telemetrySnapshot,
                                             JsonNode rawAlertPayload,
                                             AlertLevel alertLevel,
                                             AlertPointStateRecord existing) {
        AlertPointStateRecord current = new AlertPointStateRecord();
        current.setId(existing == null ? null : existing.getId());
        current.setMpsId(point.mpsId());
        current.setPointId(point.pointId());
        current.setPointName(point.name());
        current.setCategoryName(point.categoryName());
        current.setProjectId(project.projectId());
        current.setProjectName(resolveProjectName(point.projectName(), project.projectName()));
        current.setAlertLevel(alertLevel.getCode());
        current.setAlertLevelText(alertLevel.getText());
        current.setAbnormal(alertLevel.isAbnormal());
        current.setValueValue(telemetrySnapshot == null ? null : telemetrySnapshot.value());
        current.setDiffValue(telemetrySnapshot == null ? null : telemetrySnapshot.diffValue());
        current.setAccValue(telemetrySnapshot == null ? null : telemetrySnapshot.accValue());
        current.setSpeedValue(telemetrySnapshot == null ? null : telemetrySnapshot.speed());
        current.setLastSeenAt(LocalDateTime.now());
        current.setLastAbnormalAt(alertLevel.isAbnormal()
                ? LocalDateTime.now()
                : existing == null ? null : existing.getLastAbnormalAt());
        current.setLastNotifiedLevel(existing == null ? null : existing.getLastNotifiedLevel());
        current.setLastNotifiedAt(existing == null ? null : existing.getLastNotifiedAt());
        current.setRawAlertJson(writeJson(rawAlertPayload));
        current.setRawTelemetryJson(writeJson(telemetrySnapshot == null ? null : telemetrySnapshot.rawPayload()));
        return current;
    }

    private boolean shouldNotify(AlertPointStateRecord existing, AlertPointStateRecord current) {
        if (!current.isAbnormal()) {
            return false;
        }
        if (existing != null && !isNotificationCooldownElapsed(existing.getLastNotifiedAt())) {
            return false;
        }
        if (existing == null || existing.getLastNotifiedLevel() == null) {
            return true;
        }
        BigDecimal previousLevel = existing.getLastNotifiedLevel();
        return previousLevel.compareTo(current.getAlertLevel()) != 0;
    }

    private boolean isNotificationCooldownElapsed(LocalDateTime lastNotifiedAt) {
        if (lastNotifiedAt == null) {
            return true;
        }
        long cooldownMs = Math.max(0L, alertModuleProperties.getNotification().getCooldownMs());
        return cooldownMs == 0L || !lastNotifiedAt.plus(cooldownMs, ChronoUnit.MILLIS).isAfter(LocalDateTime.now());
    }

    private void savePollLog(AlertPollLogRecord pollLog) {
        pollLog.setFinishedAt(LocalDateTime.now());
        alertPollLogMapper.insert(pollLog);
    }

    private String resolveProjectName(String preferred, String fallback) {
        return StringUtils.hasText(preferred) ? preferred : fallback;
    }

    private String writeJson(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(node);
        } catch (JsonProcessingException ex) {
            log.warn("[alert-module] failed to serialize raw payload", ex);
            return null;
        }
    }
}
