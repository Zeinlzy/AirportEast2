package com.qtz.airporteast2.alert.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Collectors;

@Component
@ConditionalOnExpression(
        "'${alert.module.enabled:true}' == 'true' " +
                "and T(org.springframework.util.StringUtils).hasText('${alert.module.datasource.url:}')"
)
public class AlertModuleSchemaInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AlertModuleSchemaInitializer.class);

    private static final String ALERT_MONITOR_CONFIG_TABLE = "alert_monitor_config";
    private static final String ALERT_POINT_STATE_TABLE = "alert_point_state";
    private static final String ALERT_POLL_LOG_TABLE = "alert_poll_log";
    private static final String ALERT_SMS_LOG_TABLE = "alert_sms_log";

    private static final String CREATE_ALERT_MONITOR_CONFIG_SCRIPT = "V11__create_alert_monitor_config.sql";
    private static final String CREATE_ALERT_POINT_STATE_SCRIPT = "V12__create_alert_point_state.sql";
    private static final String CREATE_ALERT_POLL_LOG_SCRIPT = "V13__create_alert_poll_log.sql";
    private static final String CREATE_ALERT_SMS_LOG_SCRIPT = "V14__create_alert_sms_log.sql";

    private final DataSource dataSource;
    private final AlertModuleDataSourceProperties properties;
    private final ResourcePatternResolver resourcePatternResolver;

    public AlertModuleSchemaInitializer(@Qualifier("alertModuleDataSource") DataSource dataSource,
                                        AlertModuleDataSourceProperties properties,
                                        ResourcePatternResolver resourcePatternResolver) {
        this.dataSource = dataSource;
        this.properties = properties;
        this.resourcePatternResolver = resourcePatternResolver;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isAutoInitialize()) {
            log.info("Alert module schema auto initialization is disabled");
            return;
        }

        try (Connection connection = dataSource.getConnection()) {
            initializeSchema(connection);
        } catch (SQLException | IOException ex) {
            throw new IllegalStateException("Failed to initialize alert module schema", ex);
        }
    }

    void initializeSchema(Connection connection) throws SQLException, IOException {
        applyIfNeeded(connection, CREATE_ALERT_MONITOR_CONFIG_SCRIPT, () -> !tableExists(connection, ALERT_MONITOR_CONFIG_TABLE));
        applyIfNeeded(connection, CREATE_ALERT_POINT_STATE_SCRIPT, () -> !tableExists(connection, ALERT_POINT_STATE_TABLE));
        applyIfNeeded(connection, CREATE_ALERT_POLL_LOG_SCRIPT, () -> !tableExists(connection, ALERT_POLL_LOG_TABLE));
        applyIfNeeded(connection, CREATE_ALERT_SMS_LOG_SCRIPT, () -> !tableExists(connection, ALERT_SMS_LOG_TABLE));
    }

    private void applyIfNeeded(Connection connection, String scriptName, SqlCheck condition) throws SQLException, IOException {
        if (!condition.get()) {
            return;
        }
        Resource script = loadScripts().get(scriptName);
        if (script == null) {
            throw new IllegalStateException("Schema script not found: " + scriptName);
        }
        log.info("Applying alert schema script {}", scriptName);
        ScriptUtils.executeSqlScript(connection, new EncodedResource(script, StandardCharsets.UTF_8));
    }

    private boolean tableExists(Connection connection, String tableName) throws SQLException {
        DatabaseMetaData metaData = connection.getMetaData();
        try (ResultSet tables = metaData.getTables(connection.getCatalog(), null, tableName, new String[]{"TABLE"})) {
            return tables.next();
        }
    }

    private Map<String, Resource> loadScripts() throws IOException {
        return Arrays.stream(resourcePatternResolver.getResources(properties.getSchemaLocations()))
                .sorted(Comparator.comparing(resource -> resource.getFilename() == null ? "" : resource.getFilename()))
                .collect(Collectors.toMap(
                        resource -> resource.getFilename() == null ? resource.getDescription() : resource.getFilename(),
                        resource -> resource,
                        (left, right) -> left
                ));
    }

    @FunctionalInterface
    private interface SqlCheck {
        boolean get() throws SQLException;
    }
}
