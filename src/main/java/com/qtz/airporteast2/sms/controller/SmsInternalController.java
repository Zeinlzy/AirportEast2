package com.qtz.airporteast2.sms.controller;

import com.qtz.airporteast2.data.model.Result;
import com.qtz.airporteast2.sms.model.SmsSendResult;
import com.qtz.airporteast2.sms.model.SmsTestSendRequest;
import com.qtz.airporteast2.sms.service.AliyunSmsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/internal/sms")
@ConditionalOnProperty(name = {"sms.enabled", "sms.internal-test-endpoint-enabled"}, havingValue = "true")
@Tag(name = "短信服务", description = "内部短信测试接口")
public class SmsInternalController {

    private final AliyunSmsService aliyunSmsService;

    public SmsInternalController(AliyunSmsService aliyunSmsService) {
        this.aliyunSmsService = aliyunSmsService;
    }

    @PostMapping("/test-send")
    @Operation(
            summary = "发送测试短信",
            description = "发送一条短信测试请求。若未传 templateCode，则使用系统默认告警模板。",
            responses = @ApiResponse(
                    responseCode = "200",
                    description = "发送请求处理完成",
                    content = @Content(schema = @Schema(implementation = Result.class))
            )
    )
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = SmsTestSendRequest.class),
                    examples = @ExampleObject(
                            name = "默认示例",
                            value = """
                                    {
                                      "phoneNumber": "15679700429",
                                      "templateCode": "SMS_504910437",
                                      "templateParams": {
                                        "mpsName": "测试监测点",
                                        "alertLevel": "黄色预警",
                                        "accValue": "12.5",
                                        "speed": "0.8"
                                      }
                                    }
                                    """
                    )
            )
    )
    public Result<SmsSendResult> testSend(@Valid @RequestBody SmsTestSendRequest request) {
        SmsSendResult result = StringUtils.hasText(request.getTemplateCode())
                ? aliyunSmsService.send(
                        request.getPhoneNumber(),
                        request.getTemplateCode(),
                        request.getTemplateParams(),
                        request.getOutId(),
                        request.getSmsUpExtendCode()
                )
                : aliyunSmsService.sendAlert(
                        request.getPhoneNumber(),
                        request.getTemplateParams(),
                        request.getOutId(),
                        request.getSmsUpExtendCode()
                );
        return Result.ok(result);
    }
}
