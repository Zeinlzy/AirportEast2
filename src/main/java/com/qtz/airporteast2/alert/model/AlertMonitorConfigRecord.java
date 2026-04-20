package com.qtz.airporteast2.alert.model;

public class AlertMonitorConfigRecord {

    private Long id;
    private boolean enabled;
    private Integer projectId;
    private String projectName;
    private String recipientsJson;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Integer getProjectId() {
        return projectId;
    }

    public void setProjectId(Integer projectId) {
        this.projectId = projectId;
    }

    public String getProjectName() {
        return projectName;
    }

    public void setProjectName(String projectName) {
        this.projectName = projectName;
    }

    public String getRecipientsJson() {
        return recipientsJson;
    }

    public void setRecipientsJson(String recipientsJson) {
        this.recipientsJson = recipientsJson;
    }
}
