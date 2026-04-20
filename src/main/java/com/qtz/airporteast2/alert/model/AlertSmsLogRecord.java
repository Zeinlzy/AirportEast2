package com.qtz.airporteast2.alert.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public class AlertSmsLogRecord {

    private Long id;
    private String mpsId;
    private String pointName;
    private String phoneNumber;
    private BigDecimal alertLevel;
    private String alertLevelText;
    private String templateCode;
    private String templateParamsJson;
    private String sendStatus;
    private String responseCode;
    private String responseMessage;
    private LocalDateTime sentAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getMpsId() { return mpsId; }
    public void setMpsId(String mpsId) { this.mpsId = mpsId; }
    public String getPointName() { return pointName; }
    public void setPointName(String pointName) { this.pointName = pointName; }
    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }
    public BigDecimal getAlertLevel() { return alertLevel; }
    public void setAlertLevel(BigDecimal alertLevel) { this.alertLevel = alertLevel; }
    public String getAlertLevelText() { return alertLevelText; }
    public void setAlertLevelText(String alertLevelText) { this.alertLevelText = alertLevelText; }
    public String getTemplateCode() { return templateCode; }
    public void setTemplateCode(String templateCode) { this.templateCode = templateCode; }
    public String getTemplateParamsJson() { return templateParamsJson; }
    public void setTemplateParamsJson(String templateParamsJson) { this.templateParamsJson = templateParamsJson; }
    public String getSendStatus() { return sendStatus; }
    public void setSendStatus(String sendStatus) { this.sendStatus = sendStatus; }
    public String getResponseCode() { return responseCode; }
    public void setResponseCode(String responseCode) { this.responseCode = responseCode; }
    public String getResponseMessage() { return responseMessage; }
    public void setResponseMessage(String responseMessage) { this.responseMessage = responseMessage; }
    public LocalDateTime getSentAt() { return sentAt; }
    public void setSentAt(LocalDateTime sentAt) { this.sentAt = sentAt; }
}
