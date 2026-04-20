package com.qtz.airporteast2.data.service;

import com.qtz.airporteast2.data.exception.DataModuleException;
import com.qtz.airporteast2.data.mapper.HubControlPointResultMapper;
import com.qtz.airporteast2.data.model.HubControlPointResultRecord;
import com.qtz.airporteast2.data.model.HubControlPointResultUpsertRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@ConditionalOnExpression(
        "'${data.module.enabled:true}' == 'true' " +
                "and T(org.springframework.util.StringUtils).hasText('${data.module.datasource.url:}')"
)
public class HubControlPointResultService {

    private final HubControlPointResultMapper hubControlPointResultMapper;

    public HubControlPointResultService(HubControlPointResultMapper hubControlPointResultMapper) {
        this.hubControlPointResultMapper = hubControlPointResultMapper;
    }

    @Transactional(transactionManager = "dataModuleTransactionManager", rollbackFor = Exception.class)
    public HubControlPointResultRecord create(HubControlPointResultUpsertRequest request) {
        HubControlPointResultRecord record = buildRecord(null, request);
        assertPointCodeAvailable(record.getPointCode(), null);
        hubControlPointResultMapper.insert(record);
        return record;
    }

    public List<HubControlPointResultRecord> findAll() {
        return hubControlPointResultMapper.findAll();
    }

    public HubControlPointResultRecord findById(Integer id) {
        Integer normalizedId = normalizeId(id);
        HubControlPointResultRecord record = hubControlPointResultMapper.findById(normalizedId);
        if (record == null) {
            throw recordNotFound(normalizedId);
        }
        return record;
    }

    public HubControlPointResultRecord findByPointCode(String pointCode) {
        String normalizedPointCode = normalizePointCode(pointCode);
        HubControlPointResultRecord record = hubControlPointResultMapper.findByPointCode(normalizedPointCode);
        if (record == null) {
            throw DataModuleException.notFound(
                    "DATA_HUB_CONTROL_POINT_CODE_NOT_FOUND",
                    "未找到对应的枢纽控制点成果记录",
                    List.of("点号：" + normalizedPointCode),
                    "请确认该点号存在后重试"
            );
        }
        return record;
    }

    @Transactional(transactionManager = "dataModuleTransactionManager", rollbackFor = Exception.class)
    public HubControlPointResultRecord update(Integer id, HubControlPointResultUpsertRequest request) {
        Integer normalizedId = normalizeId(id);
        HubControlPointResultRecord existing = hubControlPointResultMapper.findById(normalizedId);
        if (existing == null) {
            throw recordNotFound(normalizedId);
        }

        HubControlPointResultRecord updated = buildRecord(normalizedId, request);
        assertPointCodeAvailable(updated.getPointCode(), normalizedId);
        int rows = hubControlPointResultMapper.updateById(updated);
        if (rows == 0) {
            throw recordNotFound(normalizedId);
        }
        return updated;
    }

    @Transactional(transactionManager = "dataModuleTransactionManager", rollbackFor = Exception.class)
    public void delete(Integer id) {
        Integer normalizedId = normalizeId(id);
        HubControlPointResultRecord existing = hubControlPointResultMapper.findById(normalizedId);
        if (existing == null) {
            throw recordNotFound(normalizedId);
        }
        int rows = hubControlPointResultMapper.deleteById(normalizedId);
        if (rows == 0) {
            throw recordNotFound(normalizedId);
        }
    }

    private HubControlPointResultRecord buildRecord(Integer id, HubControlPointResultUpsertRequest request) {
        if (request == null) {
            throw DataModuleException.badRequest(
                    "DATA_HUB_CONTROL_POINT_REQUEST_REQUIRED",
                    "请求体不能为空",
                    List.of("请提交枢纽控制点成果记录"),
                    "请使用 JSON 请求体提交新增或更新数据"
            );
        }

        BigDecimal coordinateX = request.getCoordinateX();
        BigDecimal coordinateY = request.getCoordinateY();
        validateCoordinatePair(coordinateX, coordinateY);

        HubControlPointResultRecord record = new HubControlPointResultRecord();
        record.setId(id);
        record.setPointCode(normalizePointCode(request.getPointCode()));
        record.setCoordinateX(coordinateX);
        record.setCoordinateY(coordinateY);
        record.setElevation(request.getElevation());
        record.setRemark(normalizeOptionalText(request.getRemark()));
        return record;
    }

    private void assertPointCodeAvailable(String pointCode, Integer currentId) {
        HubControlPointResultRecord existing = hubControlPointResultMapper.findByPointCode(pointCode);
        if (existing != null && !existing.getId().equals(currentId)) {
            throw DataModuleException.conflict(
                    "DATA_HUB_CONTROL_POINT_DUPLICATE",
                    "点号已存在，无法重复保存",
                    List.of("点号：" + pointCode),
                    "请修改点号后重试"
            );
        }
    }

    private void validateCoordinatePair(BigDecimal coordinateX, BigDecimal coordinateY) {
        if ((coordinateX == null) != (coordinateY == null)) {
            throw DataModuleException.badRequest(
                    "DATA_HUB_CONTROL_POINT_COORDINATE_INCOMPLETE",
                    "坐标X和坐标Y需要同时填写或同时为空",
                    List.of("当前只填写了一个平面坐标值"),
                    "请同时提供 coordinateX 和 coordinateY，或同时留空"
            );
        }
    }

    private Integer normalizeId(Integer id) {
        if (id == null || id <= 0) {
            throw DataModuleException.badRequest(
                    "DATA_HUB_CONTROL_POINT_ID_INVALID",
                    "记录ID不合法",
                    List.of("记录ID必须为正整数"),
                    "请检查路径中的 id 参数"
            );
        }
        return id;
    }

    private String normalizePointCode(String pointCode) {
        if (pointCode == null || pointCode.isBlank()) {
            throw DataModuleException.badRequest(
                    "DATA_HUB_CONTROL_POINT_CODE_REQUIRED",
                    "点号不能为空",
                    List.of("请在请求体中填写 pointCode"),
                    "例如：{\"pointCode\":\"SDCPI01\"}"
            );
        }
        return pointCode.trim();
    }

    private String normalizeOptionalText(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private DataModuleException recordNotFound(Integer id) {
        return DataModuleException.notFound(
                "DATA_HUB_CONTROL_POINT_NOT_FOUND",
                "未找到对应的枢纽控制点成果记录",
                List.of("记录ID：" + id),
                "请确认该记录存在后重试"
        );
    }
}
