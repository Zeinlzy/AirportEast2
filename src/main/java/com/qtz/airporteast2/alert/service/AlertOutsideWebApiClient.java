package com.qtz.airporteast2.alert.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.qtz.airporteast2.alert.config.AlertSourceProperties;
import com.qtz.airporteast2.alert.exception.AlertModuleException;
import com.qtz.airporteast2.alert.model.AlertLevel;
import com.qtz.airporteast2.alert.model.AlertMeasurementPoint;
import com.qtz.airporteast2.alert.model.AlertTelemetrySnapshot;
import com.qtz.airporteast2.alert.model.AlertThirdPartyProject;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@ConditionalOnProperty(name = "alert.module.enabled", havingValue = "true")
public class AlertOutsideWebApiClient {

    private static final String ACCESS_TOKEN_PARAM = "param.access_token";
    private static final String PROJECT_ID_PARAM = "param.prjId";
    private static final String MPS_ID_PARAM = "param.mpsId";
    private static final String[] ALERT_LEVEL_FIELDS = {"AlertLevel", "alertLevel", "alert_level", "warnLevel", "warningLevel", "level"};

    private final WebClient webClient;
    private final AlertSourceProperties properties;

    public AlertOutsideWebApiClient(@Qualifier("alertWebClient") WebClient webClient,
                                    AlertSourceProperties properties) {
        this.webClient = webClient;
        this.properties = properties;
    }

    public AlertSession openSession() {
        validateBaseConfiguration();
        return new AlertSession(login());
    }

    public AlertThirdPartyProject fetchProject(AlertSession session, Integer projectId) {
        if (projectId == null) {
            throw AlertModuleException.badRequest(
                    "ALERT_PROJECT_ID_REQUIRED",
                    "projectId 不能为空",
                    List.of("Alert 模块当前按单项目模式运行"),
                    "请先配置项目 ID"
            );
        }
        return executeWithSessionRetry(session, () -> {
            Map<String, String> queryParams = new LinkedHashMap<>();
            queryParams.put(ACCESS_TOKEN_PARAM, session.getAccessToken());
            queryParams.put(PROJECT_ID_PARAM, String.valueOf(projectId));
            JsonNode response = performGet(properties.getOutsideWebApi().getProjectListPath(), queryParams);
            List<AlertThirdPartyProject> projects = parseProjects(response);
            return projects.stream()
                    .filter(project -> projectId.equals(project.projectId()))
                    .findFirst()
                    .orElseThrow(() -> AlertModuleException.notFound(
                            "ALERT_PROJECT_NOT_FOUND",
                            "第三方系统未返回配置项目",
                            List.of("projectId=" + projectId),
                            "请核对项目 ID 和第三方账号权限"
                    ));
        });
    }

    public List<AlertMeasurementPoint> fetchMeasurementPoints(AlertSession session, AlertThirdPartyProject project) {
        return executeWithSessionRetry(session, () -> {
            Map<String, String> queryParams = new LinkedHashMap<>();
            queryParams.put(ACCESS_TOKEN_PARAM, session.getAccessToken());
            queryParams.put(PROJECT_ID_PARAM, String.valueOf(project.projectId()));
            if (properties.getOutsideWebApi().getCategoryId() != null) {
                queryParams.put("param.categoryId", String.valueOf(properties.getOutsideWebApi().getCategoryId()));
            }
            if (properties.getOutsideWebApi().getIncludeStop() != null) {
                queryParams.put("param.includeStop", String.valueOf(properties.getOutsideWebApi().getIncludeStop()));
            }
            JsonNode response = performGet(properties.getOutsideWebApi().getMpsPath(), queryParams);
            return parseMeasurementPoints(response, project);
        });
    }

    public Map<String, AlertTelemetrySnapshot> fetchTelemetryMap(AlertSession session, Collection<AlertMeasurementPoint> points) {
        Set<String> mpsIds = new LinkedHashSet<>();
        for (AlertMeasurementPoint point : points) {
            if (point != null && StringUtils.hasText(point.mpsId())) {
                mpsIds.add(point.mpsId());
            }
        }
        if (mpsIds.isEmpty()) {
            return Map.of();
        }
        return executeWithSessionRetry(session, () -> {
            Map<String, String> queryParams = new LinkedHashMap<>();
            queryParams.put(ACCESS_TOKEN_PARAM, session.getAccessToken());
            queryParams.put(MPS_ID_PARAM, String.join(",", mpsIds));
            JsonNode response = performGet(properties.getOutsideWebApi().getTelemetryPath(), queryParams);
            return parseTelemetryMap(response);
        });
    }

    public AlertLevelPayload fetchAlertLevel(AlertSession session, String mpsId) {
        if (!StringUtils.hasText(mpsId)) {
            throw AlertModuleException.badRequest(
                    "ALERT_MPS_ID_REQUIRED",
                    "mpsId 不能为空",
                    List.of("测点 ID 缺失"),
                    "请检查项目测点列表"
            );
        }
        return executeWithSessionRetry(session, () -> {
            Map<String, String> queryParams = new LinkedHashMap<>();
            queryParams.put(ACCESS_TOKEN_PARAM, session.getAccessToken());
            queryParams.put(MPS_ID_PARAM, mpsId);
            JsonNode response = performGet(properties.getOutsideWebApi().getAlertPath(), queryParams);
            JsonNode alertNode = findAlertNode(response == null ? null : response.path("data"), mpsId);
            if (alertNode == null) {
                alertNode = findAlertNode(response, mpsId);
            }
            BigDecimal code = decimalValue(alertNode, ALERT_LEVEL_FIELDS);
            return new AlertLevelPayload(AlertLevel.fromCode(code), response);
        });
    }

    private <T> T executeWithSessionRetry(AlertSession session, java.util.function.Supplier<T> supplier) {
        Exception firstError = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                return supplier.get();
            } catch (Exception ex) {
                firstError = ex;
                if (attempt == 0) {
                    session.setAccessToken(login());
                    continue;
                }
                break;
            }
        }
        if (firstError instanceof RuntimeException runtimeException) {
            throw runtimeException;
        }
        throw AlertModuleException.unavailable(
                "ALERT_SOURCE_REQUEST_FAILED",
                firstError == null ? "第三方预警接口调用失败" : firstError.getMessage(),
                List.of(),
                "请检查第三方接口配置和网络连通性"
        );
    }

    private String login() {
        validateBaseConfiguration();
        AlertSourceProperties.OutsideWebApi outside = properties.getOutsideWebApi();
        if (!StringUtils.hasText(outside.getUsername()) || !StringUtils.hasText(outside.getPassword())) {
            throw AlertModuleException.badRequest(
                    "ALERT_SOURCE_CREDENTIALS_REQUIRED",
                    "第三方预警接口账号未配置",
                    List.of("缺少 username 或 password"),
                    "请补充 alert.source.outside-web-api.username/password"
            );
        }

        MultiValueMap<String, String> formBody = new LinkedMultiValueMap<>();
        formBody.add("userId", outside.getUsername().trim());
        formBody.add("pass", outside.getPassword().trim());
        formBody.add("clientType", StringUtils.hasText(outside.getClientType()) ? outside.getClientType().trim() : "Server");

        JsonNode response = exchangeJson(
                webClient.post()
                        .uri(outside.getAuthPath())
                        .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_FORM_URLENCODED_VALUE)
                        .bodyValue(formBody)
                        .retrieve()
                        .bodyToMono(JsonNode.class));

        assertSuccess(response, "第三方预警接口登录失败");
        String accessToken = textValue(response.path("data"), "RandCode");
        if (!StringUtils.hasText(accessToken)) {
            throw AlertModuleException.unavailable(
                    "ALERT_SOURCE_LOGIN_TOKEN_MISSING",
                    "第三方预警接口登录成功但未返回访问令牌",
                    List.of("字段 data.RandCode 缺失"),
                    "请核对第三方登录接口返回结构"
            );
        }
        return accessToken;
    }

    private List<AlertThirdPartyProject> parseProjects(JsonNode response) {
        List<AlertThirdPartyProject> projects = new ArrayList<>();
        collectProjects(response == null ? null : response.path("data"), projects);
        return projects;
    }

    private void collectProjects(JsonNode node, List<AlertThirdPartyProject> projects) {
        if (node == null || node.isNull()) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                collectProjects(child, projects);
            }
            return;
        }
        if (!node.isObject()) {
            return;
        }
        Integer projectId = integerValue(node, "projectId", "prjId", "id");
        String projectName = textValue(node, "projectName", "name");
        String projectCode = textValue(node, "projectCode", "prjKey", "code", "guid");
        if (projectId != null || StringUtils.hasText(projectName)) {
            projects.add(new AlertThirdPartyProject(projectId, projectName, projectCode));
        }
        Iterator<JsonNode> children = node.elements();
        while (children.hasNext()) {
            collectProjects(children.next(), projects);
        }
    }

    private List<AlertMeasurementPoint> parseMeasurementPoints(JsonNode response, AlertThirdPartyProject project) {
        List<AlertMeasurementPoint> points = new ArrayList<>();
        JsonNode dataNode = response == null ? null : response.path("data");
        if (!isArrayNode(dataNode)) {
            return points;
        }
        for (JsonNode projectNode : dataNode) {
            JsonNode mpsList = projectNode.path("mpsList");
            if (!isArrayNode(mpsList)) {
                continue;
            }
            String projectName = textValue(projectNode, "projectName", "name");
            for (JsonNode mpsNode : mpsList) {
                String mpsId = textValue(mpsNode, "id", "mpsId");
                if (!StringUtils.hasText(mpsId)) {
                    continue;
                }
                points.add(new AlertMeasurementPoint(
                        mpsId,
                        textValue(mpsNode, "guid", "pointId"),
                        textValue(mpsNode, "name", "mpsName"),
                        textValue(mpsNode, "category"),
                        project.projectId(),
                        StringUtils.hasText(projectName) ? projectName : project.projectName()
                ));
            }
        }
        return points;
    }

    private Map<String, AlertTelemetrySnapshot> parseTelemetryMap(JsonNode response) {
        Map<String, AlertTelemetrySnapshot> telemetry = new LinkedHashMap<>();
        JsonNode dataNode = resolveDataArray(response);
        if (!isArrayNode(dataNode)) {
            return telemetry;
        }
        for (JsonNode item : dataNode) {
            String mpsId = textValue(item, "mpsId", "id");
            if (!StringUtils.hasText(mpsId)) {
                continue;
            }
            telemetry.put(mpsId, new AlertTelemetrySnapshot(
                    mpsId,
                    decimalValue(item, "value"),
                    decimalValue(item, "diffValue"),
                    decimalValue(item, "accValue"),
                    decimalValue(item, "speed"),
                    item
            ));
        }
        return telemetry;
    }

    private JsonNode findAlertNode(JsonNode node, String mpsId) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                JsonNode match = findAlertNode(child, mpsId);
                if (match != null) {
                    return match;
                }
            }
            return null;
        }
        if (!node.isObject()) {
            return null;
        }

        boolean hasAlertLevel = false;
        for (String field : ALERT_LEVEL_FIELDS) {
            if (node.has(field)) {
                hasAlertLevel = true;
                break;
            }
        }
        String candidateMpsId = textValue(node, "mpsId", "id");
        if (hasAlertLevel && (!StringUtils.hasText(candidateMpsId) || mpsId.equals(candidateMpsId))) {
            return node;
        }

        Iterator<JsonNode> children = node.elements();
        while (children.hasNext()) {
            JsonNode match = findAlertNode(children.next(), mpsId);
            if (match != null) {
                return match;
            }
        }
        return null;
    }

    private JsonNode resolveDataArray(JsonNode response) {
        JsonNode dataNode = response == null ? null : response.get("data");
        if (dataNode != null && dataNode.isArray()) {
            return dataNode;
        }
        if (dataNode != null && dataNode.isObject()) {
            JsonNode nestedData = dataNode.get("data");
            if (nestedData != null && nestedData.isArray()) {
                return nestedData;
            }
        }
        return null;
    }

    private JsonNode performGet(String path, Map<String, String> queryParams) {
        JsonNode response = exchangeJson(
                webClient.get()
                        .uri(uriBuilder -> {
                            var builder = uriBuilder.path(path);
                            queryParams.forEach(builder::queryParam);
                            return builder.build();
                        })
                        .retrieve()
                        .bodyToMono(JsonNode.class));
        assertSuccess(response, "第三方预警接口调用失败");
        return response;
    }

    private JsonNode exchangeJson(Mono<JsonNode> exchangeMono) {
        try {
            return exchangeMono.block(Duration.ofMillis(Math.max(1, properties.getReadTimeoutMs())));
        } catch (Exception ex) {
            throw AlertModuleException.unavailable(
                    "ALERT_SOURCE_HTTP_FAILED",
                    "第三方预警接口调用失败: " + ex.getMessage(),
                    List.of(),
                    "请检查第三方服务地址和网络连通性",
                    ex
            );
        }
    }

    private void assertSuccess(JsonNode payload, String defaultMessage) {
        if (payload == null || payload.isNull()) {
            throw AlertModuleException.unavailable(
                    "ALERT_SOURCE_EMPTY_RESPONSE",
                    defaultMessage + ": empty response",
                    List.of(),
                    "请检查第三方接口是否可用"
            );
        }
        JsonNode codeNode = payload.get("code");
        if (codeNode != null && codeNode.isNumber()) {
            int code = codeNode.asInt();
            if (code == 0 || code == 1) {
                return;
            }
            String message = textValue(payload, "message");
            throw AlertModuleException.unavailable(
                    "ALERT_SOURCE_RESPONSE_ERROR",
                    StringUtils.hasText(message) ? message : defaultMessage,
                    List.of("responseCode=" + code),
                    "请检查第三方接口返回"
            );
        }
    }

    private void validateBaseConfiguration() {
        if (!StringUtils.hasText(properties.getBaseUrl())) {
            throw AlertModuleException.badRequest(
                    "ALERT_SOURCE_BASE_URL_REQUIRED",
                    "第三方预警接口地址未配置",
                    List.of("alert.source.base-url 不能为空"),
                    "请补充第三方接口基础地址"
            );
        }
    }

    private boolean isArrayNode(JsonNode node) {
        return node != null && node.isArray();
    }

    private Integer integerValue(JsonNode node, String... fields) {
        if (node == null) {
            return null;
        }
        for (String field : fields) {
            JsonNode candidate = node.get(field);
            if (candidate == null || candidate.isNull()) {
                continue;
            }
            if (candidate.isInt() || candidate.isLong()) {
                return candidate.asInt();
            }
            String text = candidate.asText(null);
            if (!StringUtils.hasText(text)) {
                continue;
            }
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private BigDecimal decimalValue(JsonNode node, String... fields) {
        if (node == null) {
            return null;
        }
        for (String field : fields) {
            JsonNode candidate = node.get(field);
            if (candidate == null || candidate.isNull()) {
                continue;
            }
            if (candidate.isNumber()) {
                return candidate.decimalValue();
            }
            String text = candidate.asText(null);
            if (!StringUtils.hasText(text)) {
                continue;
            }
            try {
                return new BigDecimal(text.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private String textValue(JsonNode node, String... fields) {
        if (node == null) {
            return null;
        }
        for (String field : fields) {
            JsonNode candidate = node.get(field);
            if (candidate == null || candidate.isNull()) {
                continue;
            }
            String value = candidate.asText(null);
            if (StringUtils.hasText(value)) {
                return value;
            }
        }
        return null;
    }

    public static final class AlertSession {
        private String accessToken;

        public AlertSession(String accessToken) {
            this.accessToken = accessToken;
        }

        public String getAccessToken() {
            return accessToken;
        }

        public void setAccessToken(String accessToken) {
            this.accessToken = accessToken;
        }
    }

    public record AlertLevelPayload(AlertLevel alertLevel, JsonNode rawPayload) {
    }
}
