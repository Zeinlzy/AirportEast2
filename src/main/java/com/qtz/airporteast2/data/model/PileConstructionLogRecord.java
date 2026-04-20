package com.qtz.airporteast2.data.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Schema(description = "Pile construction log record")
public class PileConstructionLogRecord {

    @Schema(description = "Record ID", example = "1")
    private Integer id;

    @Schema(description = "Pile number", example = "Z445", required = true)
    private String pileNumber;

    @Schema(description = "Planned start date", example = "2026-03-01")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate plannedStartDate;

    @Schema(description = "Planned end date", example = "2026-03-15")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate plannedEndDate;

    @Schema(description = "Actual start date", example = "2026-03-03")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate actualStartDate;

    @Schema(description = "Actual end date", example = "2026-03-16")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate actualEndDate;

    @Schema(description = "Progress status", example = "In Progress")
    private String status;

    @Schema(description = "Designed pile top elevation", example = "2.45")
    private BigDecimal designedPileTopElevation;

    @Schema(description = "Designed pile bottom elevation", example = "-14")
    private BigDecimal designedPileBottomElevation;

    @Schema(description = "Designed pile length", example = "16.45")
    private BigDecimal designedPileLength;

    @Schema(description = "Overpour height", example = "0.3")
    private BigDecimal overpourHeight;

    @Schema(description = "Designed volume", example = "8.4152")
    private BigDecimal designedVolume;

    @Schema(description = "Concrete grade", example = "C30 P6")
    private String concreteGrade;

    @Schema(description = "Original ground elevation", example = "4.25")
    private BigDecimal originalGroundElevation;

    @Schema(description = "Casing top elevation", example = "4.62")
    private BigDecimal casingTopElevation;

    @Schema(description = "Hole depth", example = "18.62")
    private BigDecimal holeDepth;

    @Schema(description = "Actual hole depth", example = "18.7")
    private BigDecimal actualHoleDepth;

    @Schema(description = "Reported volume", example = "8.5")
    private BigDecimal reportedVolume;

    @Schema(description = "Actual poured volume", example = "9")
    private BigDecimal actualPouredVolume;

    @Schema(description = "Actual pile top elevation", example = "2.8")
    private BigDecimal actualPileTopElevation;

    @Schema(description = "Actual overpour height", example = "0.35")
    private BigDecimal actualOverpourHeight;

    @Schema(description = "Pouring date", example = "2026-03-07")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate pouringDate;

    @Schema(description = "Start time", example = "14:42:00")
    @JsonFormat(pattern = "HH:mm:ss")
    private LocalTime startTime;

    @Schema(description = "End time", example = "15:05:00")
    @JsonFormat(pattern = "HH:mm:ss")
    private LocalTime endTime;

    @Schema(description = "Special situation")
    private String specialSituation;

    @Schema(description = "Duty person")
    private String dutyPerson;

    @Schema(description = "Remarks")
    private String remarks;

    @Schema(description = "Created at")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createdAt;

    @Schema(description = "Updated at")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updatedAt;

    public Integer getId() { return id; }
    public void setId(Integer id) { this.id = id; }
    public String getPileNumber() { return pileNumber; }
    public void setPileNumber(String pileNumber) { this.pileNumber = pileNumber; }
    public LocalDate getPlannedStartDate() { return plannedStartDate; }
    public void setPlannedStartDate(LocalDate plannedStartDate) { this.plannedStartDate = plannedStartDate; }
    public LocalDate getPlannedEndDate() { return plannedEndDate; }
    public void setPlannedEndDate(LocalDate plannedEndDate) { this.plannedEndDate = plannedEndDate; }
    public LocalDate getActualStartDate() { return actualStartDate; }
    public void setActualStartDate(LocalDate actualStartDate) { this.actualStartDate = actualStartDate; }
    public LocalDate getActualEndDate() { return actualEndDate; }
    public void setActualEndDate(LocalDate actualEndDate) { this.actualEndDate = actualEndDate; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public BigDecimal getDesignedPileTopElevation() { return designedPileTopElevation; }
    public void setDesignedPileTopElevation(BigDecimal designedPileTopElevation) { this.designedPileTopElevation = designedPileTopElevation; }
    public BigDecimal getDesignedPileBottomElevation() { return designedPileBottomElevation; }
    public void setDesignedPileBottomElevation(BigDecimal designedPileBottomElevation) { this.designedPileBottomElevation = designedPileBottomElevation; }
    public BigDecimal getDesignedPileLength() { return designedPileLength; }
    public void setDesignedPileLength(BigDecimal designedPileLength) { this.designedPileLength = designedPileLength; }
    public BigDecimal getOverpourHeight() { return overpourHeight; }
    public void setOverpourHeight(BigDecimal overpourHeight) { this.overpourHeight = overpourHeight; }
    public BigDecimal getDesignedVolume() { return designedVolume; }
    public void setDesignedVolume(BigDecimal designedVolume) { this.designedVolume = designedVolume; }
    public String getConcreteGrade() { return concreteGrade; }
    public void setConcreteGrade(String concreteGrade) { this.concreteGrade = concreteGrade; }
    public BigDecimal getOriginalGroundElevation() { return originalGroundElevation; }
    public void setOriginalGroundElevation(BigDecimal originalGroundElevation) { this.originalGroundElevation = originalGroundElevation; }
    public BigDecimal getCasingTopElevation() { return casingTopElevation; }
    public void setCasingTopElevation(BigDecimal casingTopElevation) { this.casingTopElevation = casingTopElevation; }
    public BigDecimal getHoleDepth() { return holeDepth; }
    public void setHoleDepth(BigDecimal holeDepth) { this.holeDepth = holeDepth; }
    public BigDecimal getActualHoleDepth() { return actualHoleDepth; }
    public void setActualHoleDepth(BigDecimal actualHoleDepth) { this.actualHoleDepth = actualHoleDepth; }
    public BigDecimal getReportedVolume() { return reportedVolume; }
    public void setReportedVolume(BigDecimal reportedVolume) { this.reportedVolume = reportedVolume; }
    public BigDecimal getActualPouredVolume() { return actualPouredVolume; }
    public void setActualPouredVolume(BigDecimal actualPouredVolume) { this.actualPouredVolume = actualPouredVolume; }
    public BigDecimal getActualPileTopElevation() { return actualPileTopElevation; }
    public void setActualPileTopElevation(BigDecimal actualPileTopElevation) { this.actualPileTopElevation = actualPileTopElevation; }
    public BigDecimal getActualOverpourHeight() { return actualOverpourHeight; }
    public void setActualOverpourHeight(BigDecimal actualOverpourHeight) { this.actualOverpourHeight = actualOverpourHeight; }
    public LocalDate getPouringDate() { return pouringDate; }
    public void setPouringDate(LocalDate pouringDate) { this.pouringDate = pouringDate; }
    public LocalTime getStartTime() { return startTime; }
    public void setStartTime(LocalTime startTime) { this.startTime = startTime; }
    public LocalTime getEndTime() { return endTime; }
    public void setEndTime(LocalTime endTime) { this.endTime = endTime; }
    public String getSpecialSituation() { return specialSituation; }
    public void setSpecialSituation(String specialSituation) { this.specialSituation = specialSituation; }
    public String getDutyPerson() { return dutyPerson; }
    public void setDutyPerson(String dutyPerson) { this.dutyPerson = dutyPerson; }
    public String getRemarks() { return remarks; }
    public void setRemarks(String remarks) { this.remarks = remarks; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}