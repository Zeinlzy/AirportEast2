package com.qtz.airporteast2.sms.service;

import com.aliyun.dysmsapi20170525.Client;
import com.aliyun.dysmsapi20170525.models.SendSmsRequest;
import com.aliyun.dysmsapi20170525.models.SendSmsResponse;
import com.aliyun.dysmsapi20170525.models.SendSmsResponseBody;
import com.aliyun.teautil.models.RuntimeOptions;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.sms.config.SmsProperties;
import com.qtz.airporteast2.sms.model.SmsSendResult;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AliyunSmsServiceTest {

    @Test
    void retriesBusinessLimitControlAndReturnsSuccess() throws Exception {
        Client client = mock(Client.class);
        SmsProperties properties = smsProperties(2);
        AliyunSmsService service = new AliyunSmsService(client, properties, new ObjectMapper());

        when(client.sendSmsWithOptions(any(SendSmsRequest.class), any(RuntimeOptions.class)))
                .thenReturn(response("isv.BUSINESS_LIMIT_CONTROL", "触发频控"))
                .thenReturn(response("OK", "OK"));

        SmsSendResult result = service.send(
                "13800138000",
                "SMS_TEST",
                Map.of("mpsName", "P1"),
                "out-1"
        );

        assertEquals("OK", result.getCode());
        verify(client, times(2)).sendSmsWithOptions(any(SendSmsRequest.class), any(RuntimeOptions.class));
    }

    private SmsProperties smsProperties(int retryMaxAttempts) {
        SmsProperties properties = new SmsProperties();
        properties.getAliyun().setSignName("测试签名");
        properties.getAliyun().setRetryMaxAttempts(retryMaxAttempts);
        properties.getAliyun().setRetryBackoffMs(0L);
        return properties;
    }

    private SendSmsResponse response(String code, String message) {
        SendSmsResponseBody body = new SendSmsResponseBody()
                .setCode(code)
                .setMessage(message)
                .setBizId("biz-1")
                .setRequestId("request-1");
        return new SendSmsResponse()
                .setStatusCode(200)
                .setBody(body);
    }
}
