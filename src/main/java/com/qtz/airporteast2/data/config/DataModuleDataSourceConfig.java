package com.qtz.airporteast2.data.config;

import com.zaxxer.hikari.HikariDataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;

@Configuration
@EnableConfigurationProperties(DataModuleDataSourceProperties.class)
@ConditionalOnExpression(
        "'${data.module.enabled:true}' == 'true' " +
                "and T(org.springframework.util.StringUtils).hasText('${data.module.datasource.url:}')"
)
@MapperScan(basePackages = "com.qtz.airporteast2.data.mapper", sqlSessionTemplateRef = "dataModuleSqlSessionTemplate")
public class DataModuleDataSourceConfig {

    @Bean(name = "dataModuleDataSource")
    public DataSource dataModuleDataSource(DataModuleDataSourceProperties props) {
        if (!StringUtils.hasText(props.getUrl())) {
            throw new IllegalStateException("data.module.datasource.url is required when data module is enabled");
        }
        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(props.getUrl());
        ds.setUsername(props.getUsername());
        ds.setPassword(props.getPassword());
        ds.setDriverClassName(props.getDriverClassName());
        return ds;
    }

    @Bean(name = "dataModuleTransactionManager")
    public PlatformTransactionManager dataModuleTransactionManager(@Qualifier("dataModuleDataSource") DataSource dataSource) {
        return new DataSourceTransactionManager(dataSource);
    }

    @Bean(name = "dataModuleSqlSessionFactory")
    public SqlSessionFactory dataModuleSqlSessionFactory(@Qualifier("dataModuleDataSource") DataSource dataSource,
                                                         DataModuleDataSourceProperties props) throws Exception {
        SqlSessionFactoryBean factoryBean = new SqlSessionFactoryBean();
        factoryBean.setDataSource(dataSource);
        factoryBean.setMapperLocations(new PathMatchingResourcePatternResolver().getResources(props.getMapperLocations()));
        factoryBean.setTypeAliasesPackage(props.getTypeAliasesPackage());
        return factoryBean.getObject();
    }

    @Bean(name = "dataModuleSqlSessionTemplate")
    public SqlSessionTemplate dataModuleSqlSessionTemplate(@Qualifier("dataModuleSqlSessionFactory") SqlSessionFactory sqlSessionFactory) {
        return new SqlSessionTemplate(sqlSessionFactory);
    }
}
