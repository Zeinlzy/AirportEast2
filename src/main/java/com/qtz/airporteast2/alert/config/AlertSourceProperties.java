package com.qtz.airporteast2.alert.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "alert.source")
public class AlertSourceProperties {

    private String baseUrl;
    private int connectTimeoutMs = 3000;
    private int readTimeoutMs = 10000;
    private OutsideWebApi outsideWebApi = new OutsideWebApi();

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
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

    public OutsideWebApi getOutsideWebApi() {
        return outsideWebApi;
    }

    public void setOutsideWebApi(OutsideWebApi outsideWebApi) {
        this.outsideWebApi = outsideWebApi;
    }

    public static class OutsideWebApi {
        private String authPath = "/api/users/login";
        private String projectListPath = "/api/project/getProjectList";
        private String mpsPath = "/api/mps/getProjectMps";
        private String telemetryPath = "/api/data/getThirdPartyDataByMpsId";
        private String alertPath = "/api/alert/getAlertInfo";
        private String username;
        private String password;
        private String clientType = "Server";
        private Integer categoryId;
        private Boolean includeStop = Boolean.FALSE;

        public String getAuthPath() {
            return authPath;
        }

        public void setAuthPath(String authPath) {
            this.authPath = authPath;
        }

        public String getProjectListPath() {
            return projectListPath;
        }

        public void setProjectListPath(String projectListPath) {
            this.projectListPath = projectListPath;
        }

        public String getMpsPath() {
            return mpsPath;
        }

        public void setMpsPath(String mpsPath) {
            this.mpsPath = mpsPath;
        }

        public String getTelemetryPath() {
            return telemetryPath;
        }

        public void setTelemetryPath(String telemetryPath) {
            this.telemetryPath = telemetryPath;
        }

        public String getAlertPath() {
            return alertPath;
        }

        public void setAlertPath(String alertPath) {
            this.alertPath = alertPath;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public String getClientType() {
            return clientType;
        }

        public void setClientType(String clientType) {
            this.clientType = clientType;
        }

        public Integer getCategoryId() {
            return categoryId;
        }

        public void setCategoryId(Integer categoryId) {
            this.categoryId = categoryId;
        }

        public Boolean getIncludeStop() {
            return includeStop;
        }

        public void setIncludeStop(Boolean includeStop) {
            this.includeStop = includeStop;
        }
    }
}
