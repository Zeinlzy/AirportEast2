package com.qtz.airporteast2.alert.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class AlertPointStateRecord {

    private Long id;
    private String mpsId;
    private String pointId;
    private String pointName;
    private String categoryName;
    private Integer projectId;
    private String projectName;
    private BigDecimal alertLevel;
    private String alertLevelText;
    private boolean abnormal;
    private BigDecimal valueValue;
    private BigDecimal diffValue;
    private BigDecimal accValue;
    private BigDecimal speedValue;
    private LocalDateTime lastSeenAt;
    private LocalDateTime lastAbnormalAt;
    private BigDecimal lastNotifiedLevel;
    private LocalDateTime lastNotifiedAt;
    private String rawAlertJson;
    private String rawTelemetryJson;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getMpsId() { return mpsId; }
    public void setMpsId(String mpsId) { this.mpsId = mpsId; }
    public String getPointId() { return pointId; }
    public void setPointId(String pointId) { this.pointId = pointId; }
    public String getPointName() { return pointName; }
    public void setPointName(String pointName) { this.pointName = pointName; }
    public String getCategoryName() { return categoryName; }
    public void setCategoryName(String categoryName) { this.categoryName = categoryName; }
    public Integer getProjectId() { return projectId; }
    public void setProjectId(Integer projectId) { this.projectId = projectId; }
    public String getProjectName() { return projectName; }
    public void setProjectName(String projectName) { this.projectName = projectName; }
    public BigDecimal getAlertLevel() { return alertLevel; }
    public void setAlertLevel(BigDecimal alertLevel) { this.alertLevel = alertLevel; }
    public String getAlertLevelText() { return alertLevelText; }
    public void setAlertLevelText(String alertLevelText) { this.alertLevelText = alertLevelText; }
    public boolean isAbnormal() { return abnormal; }
    public void setAbnormal(boolean abnormal) { this.abnormal = abnormal; }
    public BigDecimal getValueValue() { return valueValue; }
    public void setValueValue(BigDecimal valueValue) { this.valueValue = valueValue; }
    public BigDecimal getDiffValue() { return diffValue; }
    public void setDiffValue(BigDecimal diffValue) { this.diffValue = diffValue; }
    public BigDecimal getAccValue() { return accValue; }
    public void setAccValue(BigDecimal accValue) { this.accValue = accValue; }
    public BigDecimal getSpeedValue() { return speedValue; }
    public void setSpeedValue(BigDecimal speedValue) { this.speedValue = speedValue; }
    public LocalDateTime getLastSeenAt() { return lastSeenAt; }
    public void setLastSeenAt(LocalDateTime lastSeenAt) { this.lastSeenAt = lastSeenAt; }
    public LocalDateTime getLastAbnormalAt() { return lastAbnormalAt; }
    public void setLastAbnormalAt(LocalDateTime lastAbnormalAt) { this.lastAbnormalAt = lastAbnormalAt; }
    public BigDecimal getLastNotifiedLevel() { return lastNotifiedLevel; }
    public void setLastNotifiedLevel(BigDecimal lastNotifiedLevel) { this.lastNotifiedLevel = lastNotifiedLevel; }
    public LocalDateTime getLastNotifiedAt() { return lastNotifiedAt; }
    public void setLastNotifiedAt(LocalDateTime lastNotifiedAt) { this.lastNotifiedAt = lastNotifiedAt; }
    public String getRawAlertJson() { return rawAlertJson; }
    public void setRawAlertJson(String rawAlertJson) { this.rawAlertJson = rawAlertJson; }
    public String getRawTelemetryJson() { return rawTelemetryJson; }
    public void setRawTelemetryJson(String rawTelemetryJson) { this.rawTelemetryJson = rawTelemetryJson; }
}
