package com.qtz.airporteast2.data.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "data.module.enabled", havingValue = "true")
public class OpenApiConfig {

    @Bean
    public OpenAPI dataModuleOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("\u673a\u573a\u4e1c\u4e8c\u6570\u636e\u6a21\u5757 API")
                        .description("\u63d0\u4f9b\u6869\u57fa\u65bd\u5de5\u53f0\u8d26\u3001\u67a2\u7ebd\u63a7\u5236\u70b9\u6210\u679c\u548c\u63a7\u5236\u70b9\u914d\u7f6e\u7b49\u63a5\u53e3")
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("\u673a\u573a\u4e1c\u4e8c\u56e2\u961f")
                                .email("support@airporteast.com"))
                        .license(new License()
                                .name("Apache 2.0")
                                .url("https://www.apache.org/licenses/LICENSE-2.0.html")));
    }
}