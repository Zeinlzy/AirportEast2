package com.qtz.airporteast2.data.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.data.exception.DataModuleException;
import com.qtz.airporteast2.data.mapper.ControlPointsConfigMapper;
import com.qtz.airporteast2.data.model.ControlPointsConfigRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@ConditionalOnExpression(
        "'${data.module.enabled:true}' == 'true' " +
                "and T(org.springframework.util.StringUtils).hasText('${data.module.datasource.url:}')"
)
public class ControlPointsConfigService {

    private final ControlPointsConfigMapper controlPointsConfigMapper;
    private final ObjectMapper objectMapper;

    public ControlPointsConfigService(ControlPointsConfigMapper controlPointsConfigMapper, ObjectMapper objectMapper) {
        this.controlPointsConfigMapper = controlPointsConfigMapper;
        this.objectMapper = objectMapper;
    }

    public JsonNode findCurrentConfig() {
        ControlPointsConfigRecord record = controlPointsConfigMapper.findLatest();
        if (record == null || record.getDataJson() == null || record.getDataJson().isBlank()) {
            return null;
        }
        return parseJson(record.getDataJson());
    }

    @Transactional(transactionManager = "dataModuleTransactionManager", rollbackFor = Exception.class)
    public JsonNode replaceCurrentConfig(JsonNode dataJson) {
        JsonNode normalized = normalizeRequest(dataJson);
        String serialized = writeJson(normalized);

        ControlPointsConfigRecord existing = controlPointsConfigMapper.findLatest();
        if (existing == null) {
            ControlPointsConfigRecord record = new ControlPointsConfigRecord();
            record.setDataJson(serialized);
            controlPointsConfigMapper.insert(record);
        } else {
            int rows = controlPointsConfigMapper.updateById(existing.getId(), serialized);
            if (rows == 0) {
                throw DataModuleException.internal(
                        "DATA_CONTROL_POINTS_CONFIG_UPDATE_FAILED",
                        "控制点配置更新失败",
                        List.of("记录ID: " + existing.getId()),
                        "请稍后重试，或检查数据库中该记录是否仍然存在",
                        null
                );
            }
        }

        return normalized;
    }

    private JsonNode normalizeRequest(JsonNode dataJson) {
        if (dataJson == null || dataJson.isNull() || dataJson.isMissingNode()) {
            throw DataModuleException.badRequest(
                    "DATA_CONTROL_POINTS_CONFIG_REQUIRED",
                    "控制点配置不能为空",
                    List.of("请在请求体中提交完整的 JSON 配置"),
                    "示例：{\"title\":\"控制点\",\"children\":[]}"
            );
        }
        return dataJson;
    }

    private JsonNode parseJson(String dataJson) {
        try {
            return objectMapper.readTree(dataJson);
        } catch (JsonProcessingException ex) {
            throw DataModuleException.internal(
                    "DATA_CONTROL_POINTS_CONFIG_PARSE_FAILED",
                    "控制点配置解析失败",
                    List.of("数据库中的 data_json 不是合法 JSON"),
                    "请检查 control_points_config 表中的配置内容",
                    ex
            );
        }
    }

    private String writeJson(JsonNode dataJson) {
        try {
            return objectMapper.writeValueAsString(dataJson);
        } catch (JsonProcessingException ex) {
            throw DataModuleException.badRequest(
                    "DATA_CONTROL_POINTS_CONFIG_SERIALIZE_FAILED",
                    "控制点配置格式不合法",
                    List.of("请求体无法序列化为 JSON"),
                    "请检查请求体中的 JSON 结构",
                    ex
            );
        }
    }
}
