package com.qtz.airporteast2.sms.model;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "短信发送结果")
public class SmsSendResult {

    @Schema(description = "手机号", example = "15679700429")
    private final String phoneNumber;
    @Schema(description = "短信签名", example = "擎天筑深圳科技")
    private final String signName;
    @Schema(description = "模板编码", example = "SMS_505075354")
    private final String templateCode;
    @Schema(description = "外部流水号", example = "test-001")
    private final String outId;
    @Schema(description = "阿里云返回码", example = "OK")
    private final String code;
    @Schema(description = "阿里云返回消息", example = "OK")
    private final String message;
    @Schema(description = "短信发送业务流水号")
    private final String bizId;
    @Schema(description = "请求 ID")
    private final String requestId;

    public SmsSendResult(
            String phoneNumber,
            String signName,
            String templateCode,
            String outId,
            String code,
            String message,
            String bizId,
            String requestId
    ) {
        this.phoneNumber = phoneNumber;
        this.signName = signName;
        this.templateCode = templateCode;
        this.outId = outId;
        this.code = code;
        this.message = message;
        this.bizId = bizId;
        this.requestId = requestId;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public String getSignName() {
        return signName;
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public String getOutId() {
        return outId;
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public String getBizId() {
        return bizId;
    }

    public String getRequestId() {
        return requestId;
    }
}
