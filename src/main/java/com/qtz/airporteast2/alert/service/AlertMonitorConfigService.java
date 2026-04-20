package com.qtz.airporteast2.alert.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.alert.exception.AlertModuleException;
import com.qtz.airporteast2.alert.mapper.AlertMonitorConfigMapper;
import com.qtz.airporteast2.alert.model.AlertMonitorConfigRecord;
import com.qtz.airporteast2.alert.model.AlertMonitorConfigRequest;
import com.qtz.airporteast2.alert.model.AlertMonitorConfigView;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

@Service
@ConditionalOnExpression(
        "'${alert.module.enabled:true}' == 'true' " +
                "and T(org.springframework.util.StringUtils).hasText('${alert.module.datasource.url:}')"
)
public class AlertMonitorConfigService {

    public static final int FIXED_PROJECT_ID = 476847;

    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {
    };

    private final AlertMonitorConfigMapper alertMonitorConfigMapper;
    private final ObjectMapper objectMapper;

    public AlertMonitorConfigService(AlertMonitorConfigMapper alertMonitorConfigMapper, ObjectMapper objectMapper) {
        this.alertMonitorConfigMapper = alertMonitorConfigMapper;
        this.objectMapper = objectMapper;
    }

    public AlertMonitorConfigRecord findCurrentRecord() {
        return normalizeRecord(alertMonitorConfigMapper.findLatest());
    }

    public AlertMonitorConfigView findCurrentConfig() {
        return toView(normalizeRecord(alertMonitorConfigMapper.findLatest()));
    }

    public List<String> readRecipients(String recipientsJson) {
        if (!StringUtils.hasText(recipientsJson)) {
            return List.of();
        }
        try {
            List<String> values = objectMapper.readValue(recipientsJson, STRING_LIST_TYPE);
            return normalizeRecipients(values);
        } catch (JsonProcessingException ex) {
            throw AlertModuleException.internal(
                    "ALERT_CONFIG_RECIPIENTS_PARSE_FAILED",
                    "Alert 配置中的收件人数据格式无效",
                    List.of("recipients_json 不是合法 JSON 数组"),
                    "请重新保存 Alert 配置",
                    ex
            );
        }
    }

    @Transactional(transactionManager = "alertModuleTransactionManager", rollbackFor = Exception.class)
    public AlertMonitorConfigView replaceCurrentConfig(AlertMonitorConfigRequest request) {
        AlertMonitorConfigRequest normalized = normalizeRequest(request);
        String recipientsJson = writeRecipients(normalized.getRecipients());

        AlertMonitorConfigRecord existing = alertMonitorConfigMapper.findLatest();
        if (existing == null) {
            AlertMonitorConfigRecord record = new AlertMonitorConfigRecord();
            record.setEnabled(normalized.isEnabled());
            record.setProjectId(normalized.getProjectId());
            record.setProjectName(normalized.getProjectName());
            record.setRecipientsJson(recipientsJson);
            alertMonitorConfigMapper.insert(record);
            return toView(record);
        }

        int rows = alertMonitorConfigMapper.updateById(
                existing.getId(),
                normalized.isEnabled(),
                normalized.getProjectId(),
                normalized.getProjectName(),
                recipientsJson
        );
        if (rows == 0) {
            throw AlertModuleException.internal(
                    "ALERT_CONFIG_UPDATE_FAILED",
                    "Alert 配置更新失败",
                    List.of("配置记录不存在或已被移除"),
                    "请稍后重试",
                    null
            );
        }

        existing.setEnabled(normalized.isEnabled());
        existing.setProjectId(normalized.getProjectId());
        existing.setProjectName(normalized.getProjectName());
        existing.setRecipientsJson(recipientsJson);
        return toView(existing);
    }

    private AlertMonitorConfigRequest normalizeRequest(AlertMonitorConfigRequest request) {
        if (request == null) {
            throw AlertModuleException.badRequest(
                    "ALERT_CONFIG_REQUIRED",
                    "Alert 配置不能为空",
                    List.of("请在请求体中提交完整配置"),
                    "示例：{\"enabled\":true,\"projectId\":1,\"recipients\":[\"13800138000\"]}"
            );
        }
        if (isProjectIdValidationRequired() && request.getProjectId() == null) {
            throw AlertModuleException.badRequest(
                    "ALERT_PROJECT_ID_REQUIRED",
                    "projectId 不能为空",
                    List.of("当前版本仅支持单项目监测"),
                    "请填写要监测的项目 ID"
            );
        }

        List<String> recipients = normalizeRecipients(request.getRecipients());
        if (request.isEnabled() && recipients.isEmpty()) {
            throw AlertModuleException.badRequest(
                    "ALERT_RECIPIENTS_REQUIRED",
                    "启用 Alert 监测时至少需要一个短信接收人",
                    List.of("recipients 不能为空"),
                    "请填写一个或多个手机号"
            );
        }

        AlertMonitorConfigRequest normalized = new AlertMonitorConfigRequest();
        normalized.setEnabled(request.isEnabled());
        normalized.setProjectId(FIXED_PROJECT_ID);
        normalized.setProjectName(StringUtils.hasText(request.getProjectName()) ? request.getProjectName().trim() : null);
        normalized.setRecipients(recipients);
        return normalized;
    }

    private List<String> normalizeRecipients(List<String> recipients) {
        if (recipients == null || recipients.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String recipient : recipients) {
            if (StringUtils.hasText(recipient)) {
                normalized.add(recipient.trim());
            }
        }
        return new ArrayList<>(normalized);
    }

    private String writeRecipients(List<String> recipients) {
        try {
            return objectMapper.writeValueAsString(recipients == null ? List.of() : recipients);
        } catch (JsonProcessingException ex) {
            throw AlertModuleException.internal(
                    "ALERT_CONFIG_RECIPIENTS_SERIALIZE_FAILED",
                    "Alert 收件人配置序列化失败",
                    List.of("recipients 无法序列化为 JSON"),
                    "请检查手机号格式",
                    ex
            );
        }
    }

    private AlertMonitorConfigView toView(AlertMonitorConfigRecord record) {
        if (record == null) {
            return null;
        }
        AlertMonitorConfigView view = new AlertMonitorConfigView();
        view.setId(record.getId());
        view.setEnabled(record.isEnabled());
        view.setProjectId(record.getProjectId());
        view.setProjectName(record.getProjectName());
        view.setRecipients(readRecipients(record.getRecipientsJson()));
        return view;
    }

    private AlertMonitorConfigRecord normalizeRecord(AlertMonitorConfigRecord record) {
        if (record == null) {
            return null;
        }
        record.setProjectId(FIXED_PROJECT_ID);
        return record;
    }

    private boolean isProjectIdValidationRequired() {
        // Alert polling is pinned to a single external project.
        return false;
    }
}
