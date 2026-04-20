package com.qtz.airporteast2.sms.service;

import com.aliyun.dysmsapi20170525.Client;
import com.aliyun.dysmsapi20170525.models.SendSmsRequest;
import com.aliyun.dysmsapi20170525.models.SendSmsResponse;
import com.aliyun.dysmsapi20170525.models.SendSmsResponseBody;
import com.aliyun.tea.TeaException;
import com.aliyun.teautil.models.RuntimeOptions;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.sms.config.SmsProperties;
import com.qtz.airporteast2.sms.model.SmsSendResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Service
@ConditionalOnProperty(name = "sms.enabled", havingValue = "true")
public class AliyunSmsService {

    private static final Logger log = LoggerFactory.getLogger(AliyunSmsService.class);

    private final Client client;
    private final SmsProperties smsProperties;
    private final ObjectMapper objectMapper;

    public AliyunSmsService(Client client, SmsProperties smsProperties, ObjectMapper objectMapper) {
        this.client = client;
        this.smsProperties = smsProperties;
        this.objectMapper = objectMapper;
    }

    public SmsSendResult sendAlert(String phoneNumber, Map<String, String> templateParams, String outId) {
        return sendAlert(phoneNumber, templateParams, outId, null);
    }

    public SmsSendResult sendAlert(String phoneNumber, Map<String, String> templateParams, String outId, String smsUpExtendCode) {
        String templateCode = requireText(
                smsProperties.getAliyun().getAlertTemplateCode(),
                "sms.aliyun.alert-template-code 未配置"
        );
        return send(phoneNumber, templateCode, templateParams, outId, smsUpExtendCode);
    }

    public SmsSendResult send(String phoneNumber, String templateCode, Map<String, String> templateParams, String outId) {
        return send(phoneNumber, templateCode, templateParams, outId, null);
    }

    public SmsSendResult send(
            String phoneNumber,
            String templateCode,
            Map<String, String> templateParams,
            String outId,
            String smsUpExtendCode
    ) {
        String normalizedPhoneNumber = requireText(phoneNumber, "phoneNumber 不能为空");
        String normalizedTemplateCode = requireText(templateCode, "templateCode 不能为空");
        String signName = requireText(smsProperties.getAliyun().getSignName(), "sms.aliyun.sign-name 未配置");

        SendSmsRequest request = new SendSmsRequest()
                .setPhoneNumbers(normalizedPhoneNumber)
                .setSignName(signName)
                .setTemplateCode(normalizedTemplateCode);

        Map<String, String> payload = sanitizeTemplateParams(templateParams);
        if (!payload.isEmpty()) {
            request.setTemplateParam(toJson(payload));
        }
        if (StringUtils.hasText(outId)) {
            request.setOutId(outId.trim());
        }
        if (StringUtils.hasText(smsUpExtendCode)) {
            request.setSmsUpExtendCode(smsUpExtendCode.trim());
        }

        RuntimeOptions runtimeOptions = new RuntimeOptions();
        runtimeOptions.connectTimeout = smsProperties.getAliyun().getConnectTimeoutMs();
        runtimeOptions.readTimeout = smsProperties.getAliyun().getReadTimeoutMs();

        int maxAttempts = Math.max(1, smsProperties.getAliyun().getRetryMaxAttempts());
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                SendSmsResponse response = client.sendSmsWithOptions(request, runtimeOptions);
                SendSmsResponseBody body = response.getBody();
                if (body == null) {
                    if (attempt < maxAttempts) {
                        logRetry(attempt, maxAttempts, normalizedPhoneNumber, normalizedTemplateCode, "empty response body");
                        sleepBeforeRetry();
                        continue;
                    }
                    throw new IllegalStateException("阿里云短信服务未返回响应体");
                }
                if (!"OK".equalsIgnoreCase(body.getCode())) {
                    if ((isRetriableHttpStatus(response.getStatusCode()) || isRetriableAliyunCode(body.getCode()))
                            && attempt < maxAttempts) {
                        logRetry(
                                attempt,
                                maxAttempts,
                                normalizedPhoneNumber,
                                normalizedTemplateCode,
                                safeText(body.getMessage(), body.getCode())
                        );
                        sleepBeforeRetry();
                        continue;
                    }
                    throw new IllegalStateException("短信发送失败: " + safeText(body.getMessage(), body.getCode()));
                }

                SmsSendResult result = new SmsSendResult(
                        normalizedPhoneNumber,
                        signName,
                        normalizedTemplateCode,
                        request.getOutId(),
                        body.getCode(),
                        body.getMessage(),
                        body.getBizId(),
                        body.getRequestId()
                );
                log.info(
                        "Aliyun SMS sent. phone={}, templateCode={}, requestId={}, bizId={}",
                        maskPhoneNumber(normalizedPhoneNumber),
                        normalizedTemplateCode,
                        body.getRequestId(),
                        body.getBizId()
                );
                return result;
            } catch (TeaException ex) {
                String recommend = extractRecommend(ex);
                if (StringUtils.hasText(recommend)) {
                    log.warn("[sms-module] aliyun recommend={}", recommend);
                }
                if (isRetriableTeaException(ex) && attempt < maxAttempts) {
                    logRetry(
                            attempt,
                            maxAttempts,
                            normalizedPhoneNumber,
                            normalizedTemplateCode,
                            safeText(ex.getMessage(), "unknown")
                    );
                    sleepBeforeRetry();
                    continue;
                }
                throw new IllegalStateException("调用阿里云短信服务失败: " + safeText(ex.getMessage(), "unknown"), ex);
            } catch (IllegalStateException ex) {
                throw ex;
            } catch (Exception ex) {
                if (isRetriableException(ex) && attempt < maxAttempts) {
                    logRetry(
                            attempt,
                            maxAttempts,
                            normalizedPhoneNumber,
                            normalizedTemplateCode,
                            safeText(ex.getMessage(), ex.getClass().getSimpleName())
                    );
                    sleepBeforeRetry();
                    continue;
                }
                throw new IllegalStateException("调用阿里云短信服务失败: " + ex.getMessage(), ex);
            }
        }

        throw new IllegalStateException("调用阿里云短信服务失败: retry attempts exhausted");
    }

    private Map<String, String> sanitizeTemplateParams(Map<String, String> templateParams) {
        Map<String, String> sanitized = new LinkedHashMap<>();
        if (templateParams == null || templateParams.isEmpty()) {
            return sanitized;
        }

        templateParams.forEach((key, value) -> {
            if (StringUtils.hasText(key) && value != null) {
                sanitized.put(key.trim(), value);
            }
        });
        return sanitized;
    }

    private String toJson(Map<String, String> templateParams) {
        try {
            return objectMapper.writeValueAsString(templateParams);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("templateParams 不是有效的 JSON 对象", ex);
        }
    }

    private String requireText(String value, String message) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalStateException(message);
        }
        return value.trim();
    }

    private String safeText(String value, String fallback) {
        return StringUtils.hasText(value) ? value : fallback;
    }

    private boolean isRetriableTeaException(TeaException error) {
        if (error == null) {
            return false;
        }
        Integer statusCode = error.getStatusCode();
        if (isRetriableHttpStatus(statusCode)) {
            return true;
        }
        return isRetriableAliyunCode(error.getCode()) || isRetriableException(error);
    }

    private boolean isRetriableHttpStatus(Integer statusCode) {
        return statusCode != null && (statusCode == 429 || statusCode >= 500);
    }

    private boolean isRetriableAliyunCode(String code) {
        if (!StringUtils.hasText(code)) {
            return false;
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        return normalized.startsWith("ISP.")
                || normalized.contains("SYSTEM")
                || normalized.contains("SERVER")
                || normalized.contains("SERVICE_UNAVAILABLE")
                || normalized.contains("TIMEOUT")
                || normalized.contains("NETWORK")
                || normalized.contains("THROTTL")
                || normalized.contains("LIMIT_CONTROL");
    }

    private boolean isRetriableException(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof SocketTimeoutException
                    || current instanceof ConnectException
                    || current instanceof SocketException
                    || current instanceof UnknownHostException
                    || current instanceof IOException) {
                return true;
            }
            String message = current.getMessage();
            if (StringUtils.hasText(message)) {
                String normalizedMessage = message.toLowerCase(Locale.ROOT);
                if (normalizedMessage.contains("timeout")
                        || normalizedMessage.contains("timed out")
                        || normalizedMessage.contains("connection reset")
                        || normalizedMessage.contains("connection refused")
                        || normalizedMessage.contains("service unavailable")) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private void sleepBeforeRetry() {
        long backoffMs = Math.max(0L, smsProperties.getAliyun().getRetryBackoffMs());
        if (backoffMs == 0L) {
            return;
        }
        try {
            Thread.sleep(backoffMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("短信发送重试等待被中断", ex);
        }
    }

    private void logRetry(int attempt, int maxAttempts, String phoneNumber, String templateCode, String reason) {
        log.warn(
                "[sms-module] aliyun sms send failed, retrying. attempt={}/{}, phone={}, templateCode={}, reason={}",
                attempt,
                maxAttempts,
                maskPhoneNumber(phoneNumber),
                templateCode,
                reason
        );
    }

    private String extractRecommend(TeaException error) {
        if (error == null || error.getData() == null) {
            return "";
        }
        Object recommend = error.getData().get("Recommend");
        return recommend == null ? "" : String.valueOf(recommend);
    }

    private String maskPhoneNumber(String phoneNumber) {
        if (!StringUtils.hasText(phoneNumber) || phoneNumber.length() < 7) {
            return "***";
        }
        return phoneNumber.substring(0, 3) + "****" + phoneNumber.substring(phoneNumber.length() - 4);
    }
}
