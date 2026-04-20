package com.qtz.airporteast2.alert.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.alert.mapper.AlertSmsLogMapper;
import com.qtz.airporteast2.alert.model.AlertPointStateRecord;
import com.qtz.airporteast2.alert.model.AlertSmsLogRecord;
import com.qtz.airporteast2.sms.config.SmsProperties;
import com.qtz.airporteast2.sms.model.SmsSendResult;
import com.qtz.airporteast2.sms.service.AliyunSmsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AlertNotificationServiceTest {

    @Test
    void sendsRecipientsInParallel() {
        AliyunSmsService aliyunSmsService = mock(AliyunSmsService.class);
        AlertSmsLogMapper alertSmsLogMapper = mock(AlertSmsLogMapper.class);
        SmsProperties smsProperties = new SmsProperties();
        smsProperties.getAliyun().setAlertTemplateCode("SMS_ALERT");
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            CountDownLatch bothStarted = new CountDownLatch(2);
            when(aliyunSmsService.sendAlert(
                    anyString(),
                    org.mockito.ArgumentMatchers.<Map<String, String>>any(),
                    anyString()
            )).thenAnswer(invocation -> {
                bothStarted.countDown();
                assertTrue(bothStarted.await(1, TimeUnit.SECONDS));
                String phone = invocation.getArgument(0);
                return new SmsSendResult(phone, "签名", "SMS_ALERT", "out", "OK", "OK", "biz", "request");
            });
            when(alertSmsLogMapper.insert(any(AlertSmsLogRecord.class))).thenReturn(1);

            AlertNotificationService service = new AlertNotificationService(
                    provider(aliyunSmsService),
                    provider(smsProperties),
                    alertSmsLogMapper,
                    new ObjectMapper(),
                    executor
            );

            AlertNotificationService.NotificationResult result =
                    service.sendAlertNotifications(pointState(), List.of("13800138000", "13800138001"));

            assertEquals(2, result.successCount());
            assertEquals(0, result.failureCount());
        } finally {
            executor.shutdownNow();
        }
    }

    private AlertPointStateRecord pointState() {
        AlertPointStateRecord pointState = new AlertPointStateRecord();
        pointState.setMpsId("mps-1");
        pointState.setPointName("监测点1");
        pointState.setAlertLevel(BigDecimal.valueOf(2));
        pointState.setAlertLevelText("异常");
        pointState.setAbnormal(true);
        return pointState;
    }

    @SuppressWarnings("unchecked")
    private <T> ObjectProvider<T> provider(T value) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }
}
