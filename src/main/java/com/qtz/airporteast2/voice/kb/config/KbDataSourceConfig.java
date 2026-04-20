package com.qtz.airporteast2.voice.kb.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;

@Configuration
@EnableConfigurationProperties(KbDataSourceProperties.class)
@ConditionalOnProperty(name = "voice.rag.mode", havingValue = "vector")
public class KbDataSourceConfig {

    @Bean(name = "kbDataSource")
    public DataSource kbDataSource(KbDataSourceProperties props) {
        if (!StringUtils.hasText(props.getUrl())) {
            throw new IllegalStateException("kb.datasource.url is required when voice.rag.mode=vector");
        }
        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(props.getUrl());
        ds.setUsername(props.getUsername());
        ds.setPassword(props.getPassword());
        ds.setDriverClassName(props.getDriverClassName());
        return ds;
    }

    @Bean(name = "kbTransactionManager")
    public PlatformTransactionManager kbTransactionManager(@Qualifier("kbDataSource") DataSource dataSource) {
        return new DataSourceTransactionManager(dataSource);
    }

    @Bean
    public JdbcTemplate kbJdbcTemplate(@Qualifier("kbDataSource") DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }
}
