package com.qtz.airporteast2.sms.config;

import com.aliyun.dysmsapi20170525.Client;
import com.aliyun.teaopenapi.models.Config;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

@Configuration
@EnableConfigurationProperties(SmsProperties.class)
@ConditionalOnProperty(name = "sms.enabled", havingValue = "true")
public class SmsModuleConfig {

    @Bean
    public Client aliyunSmsClient(SmsProperties smsProperties) throws Exception {
        SmsProperties.Aliyun aliyun = smsProperties.getAliyun();

        if (!StringUtils.hasText(aliyun.getAccessKeyId()) || !StringUtils.hasText(aliyun.getAccessKeySecret())) {
            throw new IllegalStateException("sms.aliyun.access-key-id 或 sms.aliyun.access-key-secret 未配置");
        }
        if (!StringUtils.hasText(aliyun.getEndpoint())) {
            throw new IllegalStateException("sms.aliyun.endpoint 未配置");
        }

        Config config = new Config()
                .setCredential(buildCredentialClient(aliyun))
                .setEndpoint(aliyun.getEndpoint().trim())
                .setRegionId(StringUtils.hasText(aliyun.getRegionId()) ? aliyun.getRegionId().trim() : "cn-hangzhou")
                .setConnectTimeout(aliyun.getConnectTimeoutMs())
                .setReadTimeout(aliyun.getReadTimeoutMs());

        return new Client(config);
    }

    private com.aliyun.credentials.Client buildCredentialClient(SmsProperties.Aliyun aliyun) throws Exception {
        com.aliyun.credentials.models.Config credentialConfig = new com.aliyun.credentials.models.Config()
                .setType("access_key")
                .setAccessKeyId(aliyun.getAccessKeyId().trim())
                .setAccessKeySecret(aliyun.getAccessKeySecret().trim());
        return new com.aliyun.credentials.Client(credentialConfig);
    }
}
