package com.qtz.airporteast2.data.controller;

import com.qtz.airporteast2.data.model.PileConstructionLogIdRequest;
import com.qtz.airporteast2.data.model.PileConstructionLogPileNumberRequest;
import com.qtz.airporteast2.data.model.PileConstructionLogCreateRequest;
import com.qtz.airporteast2.data.model.PileConstructionLogRecord;
import com.qtz.airporteast2.data.model.PileConstructionLogUpdateRequest;
import com.qtz.airporteast2.data.model.PileConstructionLogUpdateByPileNumberRequest;
import com.qtz.airporteast2.data.model.PileConstructionLogWriteFields;
import com.qtz.airporteast2.data.model.Result;
import com.qtz.airporteast2.data.service.PileConstructionLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/api/data/pile-construction-log")
@ConditionalOnProperty(name = "data.module.enabled", havingValue = "true")
@Tag(name = "\u6869\u57fa\u65bd\u5de5\u53f0\u8d26", description = "\u5bfc\u5165\u3001\u67e5\u8be2\u548c\u7ef4\u62a4\u5408\u5e76\u540e\u7684 pile_construction_log \u8bb0\u5f55")
public class PileConstructionLogController {

    private static final String MODULE_UNAVAILABLE_MESSAGE =
            "Data module datasource is not configured. Please complete datasource configuration first.";

    private final ObjectProvider<PileConstructionLogService> pileConstructionLogServiceProvider;

    public PileConstructionLogController(ObjectProvider<PileConstructionLogService> pileConstructionLogServiceProvider) {
        this.pileConstructionLogServiceProvider = pileConstructionLogServiceProvider;
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "\u5bfc\u5165\u5408\u5e76\u6570\u636e Excel",
            description = "\u652f\u6301\u4e0a\u4f20\u6869\u57fa\u65bd\u5de5\u53f0\u8d26\u6a21\u677f\u6216\u9879\u76ee\u8fdb\u5ea6\u6a21\u677f\uff0c\u540e\u7aef\u4f1a\u81ea\u52a8\u8bc6\u522b\u5e76\u5199\u5165\u5408\u5e76\u540e\u7684 pile_construction_log \u8868\u3002"
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "\u5bfc\u5165\u5b8c\u6210",
                    content = @Content(schema = @Schema(implementation = ImportResultResponseDoc.class)))
    })
    public Result<PileConstructionLogService.ImportResult> importExcel(
            @Parameter(description = "Excel \u6587\u4ef6 (.xls \u6216 .xlsx)\u3002\u652f\u6301\u6a21\u677f\uff1a\u6869\u57fa\u65bd\u5de5\u53f0\u8d26\u3001\u9879\u76ee\u8fdb\u5ea6\u3002", required = true,
                    content = @Content(mediaType = MediaType.MULTIPART_FORM_DATA_VALUE))
            @RequestPart("file") MultipartFile file) throws IOException {
        return Result.ok(getService().importExcel(file));
    }

    @GetMapping
    @Operation(summary = "\u67e5\u8be2\u5168\u90e8\u5408\u5e76\u8bb0\u5f55")
    public Result<List<PileConstructionLogRecord>> findAll() {
        return Result.ok(getService().findAll());
    }

    @PostMapping(value = "/query-by-id", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "\u6309 ID \u67e5\u8be2\u8bb0\u5f55")
    public Result<PileConstructionLogRecord> findById(@RequestBody PileConstructionLogIdRequest request) {
        return Result.ok(getService().findById(request.getId()));
    }

    @GetMapping("/search")
    @Operation(summary = "\u6309\u6869\u53f7\u67e5\u8be2\u8bb0\u5f55")
    public Result<PileConstructionLogRecord> findByPileNumber(
            @Parameter(description = "\u6869\u53f7", required = true, example = "Z445")
            @RequestParam("pileNumber") String pileNumber) {
        return Result.ok(getService().findByPileNumber(pileNumber));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "\u65b0\u589e\u5408\u5e76\u8bb0\u5f55")
    public Result<PileConstructionLogRecord> create(@RequestBody PileConstructionLogCreateRequest request) {
        PileConstructionLogRecord record = toRecord(request);
        record.setPileNumber(request.getPileNumber());
        return Result.ok(getService().create(record));
    }

    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "\u6309 ID \u66f4\u65b0\u5408\u5e76\u8bb0\u5f55")
    public Result<PileConstructionLogRecord> update(@RequestBody PileConstructionLogUpdateRequest request) {
        PileConstructionLogRecord record = toRecord(request);
        record.setId(request.getId());
        record.setPileNumber(request.getPileNumber());
        return Result.ok(getService().update(record));
    }

    @PutMapping(value = "/by-pile-number", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "\u6309\u6869\u53f7\u66f4\u65b0\u5408\u5e76\u8bb0\u5f55")
    public Result<PileConstructionLogRecord> updateByPileNumber(@RequestBody PileConstructionLogUpdateByPileNumberRequest request) {
        PileConstructionLogRecord record = toRecord(request);
        record.setPileNumber(request.getPileNumber());
        return Result.ok(getService().updateByPileNumber(record));
    }

    @DeleteMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "\u6309 ID \u5220\u9664\u5408\u5e76\u8bb0\u5f55")
    public Result<Void> delete(@RequestBody PileConstructionLogIdRequest request) {
        getService().delete(request.getId());
        return Result.ok();
    }

    @DeleteMapping(value = "/by-pile-number", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "\u6309\u6869\u53f7\u5220\u9664\u5408\u5e76\u8bb0\u5f55")
    public Result<Void> deleteByPileNumber(@RequestBody PileConstructionLogPileNumberRequest request) {
        getService().deleteByPileNumber(request.getPileNumber());
        return Result.ok();
    }

    private PileConstructionLogService getService() {
        PileConstructionLogService service = pileConstructionLogServiceProvider.getIfAvailable();
        if (service == null) {
            throw new IllegalStateException(MODULE_UNAVAILABLE_MESSAGE);
        }
        return service;
    }

    private PileConstructionLogRecord toRecord(PileConstructionLogWriteFields request) {
        PileConstructionLogRecord record = new PileConstructionLogRecord();
        record.setPlannedStartDate(request.getPlannedStartDate());
        record.setPlannedEndDate(request.getPlannedEndDate());
        record.setActualStartDate(request.getActualStartDate());
        record.setActualEndDate(request.getActualEndDate());
        record.setStatus(request.getStatus());
        record.setDesignedPileTopElevation(request.getDesignedPileTopElevation());
        record.setDesignedPileBottomElevation(request.getDesignedPileBottomElevation());
        record.setDesignedPileLength(request.getDesignedPileLength());
        record.setOverpourHeight(request.getOverpourHeight());
        record.setDesignedVolume(request.getDesignedVolume());
        record.setConcreteGrade(request.getConcreteGrade());
        record.setOriginalGroundElevation(request.getOriginalGroundElevation());
        record.setCasingTopElevation(request.getCasingTopElevation());
        record.setHoleDepth(request.getHoleDepth());
        record.setActualHoleDepth(request.getActualHoleDepth());
        record.setReportedVolume(request.getReportedVolume());
        record.setActualPouredVolume(request.getActualPouredVolume());
        record.setActualPileTopElevation(request.getActualPileTopElevation());
        record.setActualOverpourHeight(request.getActualOverpourHeight());
        record.setPouringDate(request.getPouringDate());
        record.setStartTime(request.getStartTime());
        record.setEndTime(request.getEndTime());
        record.setSpecialSituation(request.getSpecialSituation());
        record.setDutyPerson(request.getDutyPerson());
        record.setRemarks(request.getRemarks());
        return record;
    }

    @Schema(name = "PileConstructionLogImportResultResponse", description = "\u5bfc\u5165\u63a5\u53e3\u54cd\u5e94")
    private static class ImportResultResponseDoc {
        @Schema(description = "\u72b6\u6001\u7801", example = "200")
        public int code;
        @Schema(description = "\u54cd\u5e94\u6d88\u606f", example = "\u6210\u529f")
        public String message;
        @Schema(description = "\u5bfc\u5165\u7ed3\u679c")
        public PileConstructionLogService.ImportResult data;
        @Schema(description = "\u8be6\u7ec6\u4fe1\u606f")
        public List<String> details;
        @Schema(description = "\u5904\u7406\u5efa\u8bae")
        public String suggestion;
    }
}
