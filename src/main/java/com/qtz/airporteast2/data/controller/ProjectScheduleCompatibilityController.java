package com.qtz.airporteast2.data.controller;

import com.qtz.airporteast2.data.exception.DataModuleException;
import com.qtz.airporteast2.data.model.PileConstructionLogRecord;
import com.qtz.airporteast2.data.model.ProjectScheduleActualDatesRequest;
import com.qtz.airporteast2.data.model.ProjectScheduleRecord;
import com.qtz.airporteast2.data.model.Result;
import com.qtz.airporteast2.data.service.PileConstructionLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/api/data/project-schedule")
@ConditionalOnProperty(name = "data.module.enabled", havingValue = "true")
@Tag(name = "项目进度兼容接口", description = "兼容旧版前端的项目进度接口，底层复用 pile_construction_log 数据")
public class ProjectScheduleCompatibilityController {

    private static final String STATUS_COMPLETED = "已完成";
    private static final String STATUS_IN_PROGRESS = "施工中";
    private static final String STATUS_PENDING = "未开始";
    private static final String MODULE_UNAVAILABLE_MESSAGE =
            "Data module datasource is not configured. Please complete datasource configuration first.";

    private final ObjectProvider<PileConstructionLogService> pileConstructionLogServiceProvider;

    public ProjectScheduleCompatibilityController(ObjectProvider<PileConstructionLogService> pileConstructionLogServiceProvider) {
        this.pileConstructionLogServiceProvider = pileConstructionLogServiceProvider;
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "兼容旧版前端的进度表导入接口")
    public Result<PileConstructionLogService.ImportResult> importProjectSchedule(@RequestPart("file") MultipartFile file) throws IOException {
        return Result.ok(getService().importExcel(file));
    }

    @GetMapping("/completed")
    @Operation(summary = "查询已完成进度记录")
    public Result<List<ProjectScheduleRecord>> getCompletedProjectSchedule() {
        return Result.ok(findByStatus(STATUS_COMPLETED));
    }

    @GetMapping("/in-progress")
    @Operation(summary = "查询施工中进度记录")
    public Result<List<ProjectScheduleRecord>> getInProgressProjectSchedule() {
        return Result.ok(findByStatus(STATUS_IN_PROGRESS));
    }

    @GetMapping("/pending")
    @Operation(summary = "查询未开始进度记录")
    public Result<List<ProjectScheduleRecord>> getPendingProjectSchedule() {
        return Result.ok(findByStatus(STATUS_PENDING));
    }

    @PostMapping(value = "/actual-dates", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "兼容旧版前端的实际时间更新接口")
    public Result<ProjectScheduleRecord> updateActualDates(@RequestBody ProjectScheduleActualDatesRequest request) {
        if (request == null || request.getModelId() == null || request.getModelId().isBlank()) {
            throw DataModuleException.badRequest(
                    "DATA_PROJECT_SCHEDULE_MODEL_ID_REQUIRED",
                    "Model ID cannot be blank",
                    List.of("Fill in modelId in the request body"),
                    "Example: {\"modelId\":\"Z445\",\"actualStartDate\":\"2026-03-03\"}"
            );
        }

        PileConstructionLogRecord updateRequest = new PileConstructionLogRecord();
        updateRequest.setPileNumber(request.getModelId());
        updateRequest.setActualStartDate(request.getActualStartDate());
        updateRequest.setActualEndDate(request.getActualEndDate());
        return Result.ok(toProjectScheduleRecord(getService().updateByPileNumber(updateRequest)));
    }

    private List<ProjectScheduleRecord> findByStatus(String status) {
        return getService().findAll().stream()
                .filter(record -> status.equals(record.getStatus()))
                .map(this::toProjectScheduleRecord)
                .toList();
    }

    private ProjectScheduleRecord toProjectScheduleRecord(PileConstructionLogRecord record) {
        ProjectScheduleRecord result = new ProjectScheduleRecord();
        result.setModelId(record.getPileNumber());
        result.setPlannedStartDate(record.getPlannedStartDate());
        result.setPlannedEndDate(record.getPlannedEndDate());
        result.setActualStartDate(record.getActualStartDate());
        result.setActualEndDate(record.getActualEndDate());
        result.setStatus(record.getStatus());
        return result;
    }

    private PileConstructionLogService getService() {
        PileConstructionLogService service = pileConstructionLogServiceProvider.getIfAvailable();
        if (service == null) {
            throw new IllegalStateException(MODULE_UNAVAILABLE_MESSAGE);
        }
        return service;
    }
}
