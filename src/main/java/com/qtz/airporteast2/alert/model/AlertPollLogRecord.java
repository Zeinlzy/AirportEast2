package com.qtz.airporteast2.alert.model;

import java.time.LocalDateTime;

public class AlertPollLogRecord {

    private Long id;
    private Integer projectId;
    private String projectName;
    private String status;
    private int pointCount;
    private int abnormalCount;
    private int smsSuccessCount;
    private int smsFailureCount;
    private String errorMessage;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Integer getProjectId() { return projectId; }
    public void setProjectId(Integer projectId) { this.projectId = projectId; }
    public String getProjectName() { return projectName; }
    public void setProjectName(String projectName) { this.projectName = projectName; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public int getPointCount() { return pointCount; }
    public void setPointCount(int pointCount) { this.pointCount = pointCount; }
    public int getAbnormalCount() { return abnormalCount; }
    public void setAbnormalCount(int abnormalCount) { this.abnormalCount = abnormalCount; }
    public int getSmsSuccessCount() { return smsSuccessCount; }
    public void setSmsSuccessCount(int smsSuccessCount) { this.smsSuccessCount = smsSuccessCount; }
    public int getSmsFailureCount() { return smsFailureCount; }
    public void setSmsFailureCount(int smsFailureCount) { this.smsFailureCount = smsFailureCount; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public LocalDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(LocalDateTime startedAt) { this.startedAt = startedAt; }
    public LocalDateTime getFinishedAt() { return finishedAt; }
    public void setFinishedAt(LocalDateTime finishedAt) { this.finishedAt = finishedAt; }
}
