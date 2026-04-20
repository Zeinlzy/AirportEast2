package com.qtz.airporteast2.data.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;

@Schema(description = "Legacy project schedule actual dates update request")
public class ProjectScheduleActualDatesRequest {

    @Schema(description = "Model ID", example = "Z445", required = true)
    private String modelId;

    @Schema(description = "Actual start date", example = "2026-03-03")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate actualStartDate;

    @Schema(description = "Actual end date", example = "2026-03-16")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate actualEndDate;

    public String getModelId() {
        return modelId;
    }

    public void setModelId(String modelId) {
        this.modelId = modelId;
    }

    public LocalDate getActualStartDate() {
        return actualStartDate;
    }

    public void setActualStartDate(LocalDate actualStartDate) {
        this.actualStartDate = actualStartDate;
    }

    public LocalDate getActualEndDate() {
        return actualEndDate;
    }

    public void setActualEndDate(LocalDate actualEndDate) {
        this.actualEndDate = actualEndDate;
    }
}
