package com.qtz.airporteast2.alert.config;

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
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

@Configuration
@EnableConfigurationProperties({AlertModuleProperties.class, AlertModuleDataSourceProperties.class})
@ConditionalOnExpression(
        "'${alert.module.enabled:true}' == 'true' " +
                "and T(org.springframework.util.StringUtils).hasText('${alert.module.datasource.url:}')"
)
@MapperScan(basePackages = "com.qtz.airporteast2.alert.mapper", sqlSessionTemplateRef = "alertModuleSqlSessionTemplate")
public class AlertModuleDataSourceConfig {

    @Bean(name = "alertModuleDataSource")
    public DataSource alertModuleDataSource(AlertModuleDataSourceProperties props) {
        if (!StringUtils.hasText(props.getUrl())) {
            throw new IllegalStateException("alert.module.datasource.url is required when alert module is enabled");
        }
        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(props.getUrl());
        ds.setUsername(props.getUsername());
        ds.setPassword(props.getPassword());
        ds.setDriverClassName(props.getDriverClassName());
        return ds;
    }

    @Bean(name = "alertModuleTransactionManager")
    public PlatformTransactionManager alertModuleTransactionManager(@Qualifier("alertModuleDataSource") DataSource dataSource) {
        return new DataSourceTransactionManager(dataSource);
    }

    @Bean(name = "alertModuleSqlSessionFactory")
    public SqlSessionFactory alertModuleSqlSessionFactory(@Qualifier("alertModuleDataSource") DataSource dataSource,
                                                          AlertModuleDataSourceProperties props) throws Exception {
        SqlSessionFactoryBean factoryBean = new SqlSessionFactoryBean();
        factoryBean.setDataSource(dataSource);
        factoryBean.setMapperLocations(new PathMatchingResourcePatternResolver().getResources(props.getMapperLocations()));
        factoryBean.setTypeAliasesPackage(props.getTypeAliasesPackage());
        return factoryBean.getObject();
    }

    @Bean(name = "alertModuleSqlSessionTemplate")
    public SqlSessionTemplate alertModuleSqlSessionTemplate(@Qualifier("alertModuleSqlSessionFactory") SqlSessionFactory sqlSessionFactory) {
        return new SqlSessionTemplate(sqlSessionFactory);
    }

    @Bean(name = "alertNotificationExecutor")
    public Executor alertNotificationExecutor(AlertModuleProperties props) {
        AlertModuleProperties.Notification notification = props.getNotification();
        int parallelism = Math.max(1, notification.getSmsSendParallelism());

        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(parallelism);
        executor.setMaxPoolSize(parallelism);
        executor.setQueueCapacity(Math.max(0, notification.getSmsSendQueueCapacity()));
        executor.setThreadNamePrefix("alert-sms-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }
}
