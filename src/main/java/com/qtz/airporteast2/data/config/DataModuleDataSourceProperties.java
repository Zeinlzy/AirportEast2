package com.qtz.airporteast2.data.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "data.module.datasource")
public class DataModuleDataSourceProperties {

    private String url = "";
    private String username = "";
    private String password = "";
    private String driverClassName = "com.mysql.cj.jdbc.Driver";
    private String mapperLocations = "classpath*:mapper/*.xml";
    private String typeAliasesPackage = "com.qtz.airporteast2.data.model";
    private boolean autoInitialize = true;
    private String schemaLocations = "classpath*:db/mysql/V*.sql";

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getDriverClassName() { return driverClassName; }
    public void setDriverClassName(String driverClassName) { this.driverClassName = driverClassName; }
    public String getMapperLocations() { return mapperLocations; }
    public void setMapperLocations(String mapperLocations) { this.mapperLocations = mapperLocations; }
    public String getTypeAliasesPackage() { return typeAliasesPackage; }
    public void setTypeAliasesPackage(String typeAliasesPackage) { this.typeAliasesPackage = typeAliasesPackage; }
    public boolean isAutoInitialize() { return autoInitialize; }
    public void setAutoInitialize(boolean autoInitialize) { this.autoInitialize = autoInitialize; }
    public String getSchemaLocations() { return schemaLocations; }
    public void setSchemaLocations(String schemaLocations) { this.schemaLocations = schemaLocations; }
}
