package com.qtz.airporteast2.sms.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

import java.util.LinkedHashMap;
import java.util.Map;

@Schema(description = "短信测试发送请求")
public class SmsTestSendRequest {

    @Schema(description = "手机号", example = "15679700429", required = true)
    @NotBlank(message = "phoneNumber 不能为空")
    private String phoneNumber;

    @Schema(description = "短信模板编码；不传时使用默认告警模板", example = "SMS_505075354")
    private String templateCode;

    @Schema(description = "外部流水号", example = "test-001")
    private String outId;

    @Schema(description = "上行扩展码", example = "")
    private String smsUpExtendCode;

    @Schema(
            description = "模板参数，键值对会序列化为 JSON 发送",
            example = "{\"mpsName\":\"测试监测点\",\"alertLevel\":\"黄色预警\",\"accValue\":\"12.5\",\"speed\":\"0.8\"}"
    )
    private Map<String, String> templateParams = new LinkedHashMap<>();

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public void setTemplateCode(String templateCode) {
        this.templateCode = templateCode;
    }

    public String getOutId() {
        return outId;
    }

    public void setOutId(String outId) {
        this.outId = outId;
    }

    public String getSmsUpExtendCode() {
        return smsUpExtendCode;
    }

    public void setSmsUpExtendCode(String smsUpExtendCode) {
        this.smsUpExtendCode = smsUpExtendCode;
    }

    public Map<String, String> getTemplateParams() {
        return templateParams;
    }

    public void setTemplateParams(Map<String, String> templateParams) {
        this.templateParams = templateParams == null ? new LinkedHashMap<>() : new LinkedHashMap<>(templateParams);
    }
}
