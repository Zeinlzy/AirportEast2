package com.qtz.airporteast2.sms.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "sms")
public class SmsProperties {

    private boolean enabled;
    private boolean internalTestEndpointEnabled = true;
    private Aliyun aliyun = new Aliyun();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isInternalTestEndpointEnabled() {
        return internalTestEndpointEnabled;
    }

    public void setInternalTestEndpointEnabled(boolean internalTestEndpointEnabled) {
        this.internalTestEndpointEnabled = internalTestEndpointEnabled;
    }

    public Aliyun getAliyun() {
        return aliyun;
    }

    public void setAliyun(Aliyun aliyun) {
        this.aliyun = aliyun;
    }

    public static class Aliyun {
        private String endpoint = "dysmsapi.aliyuncs.com";
        private String regionId = "cn-hangzhou";
        private String accessKeyId = "";
        private String accessKeySecret = "";
        private String signName = "";
        private String alertTemplateCode = "";
        private int connectTimeoutMs = 3000;
        private int readTimeoutMs = 5000;
        private int retryMaxAttempts = 3;
        private long retryBackoffMs = 1000L;

        public String getEndpoint() {
            return endpoint;
        }

        public void setEndpoint(String endpoint) {
            this.endpoint = endpoint;
        }

        public String getRegionId() {
            return regionId;
        }

        public void setRegionId(String regionId) {
            this.regionId = regionId;
        }

        public String getAccessKeyId() {
            return accessKeyId;
        }

        public void setAccessKeyId(String accessKeyId) {
            this.accessKeyId = accessKeyId;
        }

        public String getAccessKeySecret() {
            return accessKeySecret;
        }

        public void setAccessKeySecret(String accessKeySecret) {
            this.accessKeySecret = accessKeySecret;
        }

        public String getSignName() {
            return signName;
        }

        public void setSignName(String signName) {
            this.signName = signName;
        }

        public String getAlertTemplateCode() {
            return alertTemplateCode;
        }

        public void setAlertTemplateCode(String alertTemplateCode) {
            this.alertTemplateCode = alertTemplateCode;
        }

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
        }

        public int getRetryMaxAttempts() {
            return retryMaxAttempts;
        }

        public void setRetryMaxAttempts(int retryMaxAttempts) {
            this.retryMaxAttempts = retryMaxAttempts;
        }

        public long getRetryBackoffMs() {
            return retryBackoffMs;
        }

        public void setRetryBackoffMs(long retryBackoffMs) {
            this.retryBackoffMs = retryBackoffMs;
        }
    }
}
