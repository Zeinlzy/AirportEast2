package com.qtz.airporteast2.data.config;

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
import java.sql.Statement;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Collectors;

@Component
@ConditionalOnExpression(
        "'${data.module.enabled:true}' == 'true' " +
                "and T(org.springframework.util.StringUtils).hasText('${data.module.datasource.url:}')"
)
public class DataModuleSchemaInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataModuleSchemaInitializer.class);

    private static final String LEGACY_PROJECT_SCHEDULE_TABLE = "project_schedule";
    private static final String HUB_CONTROL_POINT_RESULT_TABLE = "hub_control_point_result";
    private static final String CONTROL_POINTS_CONFIG_TABLE = "control_points_config";
    private static final String PILE_CONSTRUCTION_LOG_TABLE = "pile_construction_log";
    private static final String PILE_CONSTRUCTION_LOG_PLANNED_START_DATE_COLUMN = "planned_start_date";

    private static final String CREATE_HUB_CONTROL_POINT_RESULT_SCRIPT = "V4__create_hub_control_point_result.sql";
    private static final String CREATE_CONTROL_POINTS_CONFIG_SCRIPT = "V5__create_control_points_config.sql";
    private static final String CREATE_PILE_CONSTRUCTION_LOG_SCRIPT = "V6__create_pile_construction_log.sql";
    private static final String DROP_LEGACY_PROJECT_SCHEDULE_SCRIPT = "V7__drop_project_schedule.sql";
    private static final String ALTER_PILE_CONSTRUCTION_LOG_ADD_SCHEDULE_COLUMNS_SCRIPT = "V8__alter_pile_construction_log_add_schedule_columns.sql";
    private static final String SYNC_PILE_CONSTRUCTION_LOG_STATUS_SCRIPT = "V9__sync_pile_construction_log_status.sql";
    private static final String BACKFILL_ACTUAL_DATES_FROM_POURING_DATE_SCRIPT = "V10__backfill_actual_dates_from_pouring_date.sql";

    private final DataSource dataSource;
    private final DataModuleDataSourceProperties properties;
    private final ResourcePatternResolver resourcePatternResolver;

    public DataModuleSchemaInitializer(
            @Qualifier("dataModuleDataSource") DataSource dataSource,
            DataModuleDataSourceProperties properties,
            ResourcePatternResolver resourcePatternResolver
    ) {
        this.dataSource = dataSource;
        this.properties = properties;
        this.resourcePatternResolver = resourcePatternResolver;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isAutoInitialize()) {
            log.info("Data module schema auto initialization is disabled");
            return;
        }

        try (Connection connection = dataSource.getConnection()) {
            initializeSchema(connection);
        } catch (SQLException | IOException ex) {
            throw new IllegalStateException("Failed to initialize data module schema", ex);
        }
    }

    void initializeSchema(Connection connection) throws SQLException, IOException {
        applyIfNeeded(
                connection,
                CREATE_HUB_CONTROL_POINT_RESULT_SCRIPT,
                () -> !tableExists(connection, HUB_CONTROL_POINT_RESULT_TABLE)
        );
        applyIfNeeded(
                connection,
                CREATE_CONTROL_POINTS_CONFIG_SCRIPT,
                () -> !tableExists(connection, CONTROL_POINTS_CONFIG_TABLE)
        );
        applyIfNeeded(
                connection,
                CREATE_PILE_CONSTRUCTION_LOG_SCRIPT,
                () -> !tableExists(connection, PILE_CONSTRUCTION_LOG_TABLE)
        );
        applyIfNeeded(
                connection,
                ALTER_PILE_CONSTRUCTION_LOG_ADD_SCHEDULE_COLUMNS_SCRIPT,
                () -> tableExists(connection, PILE_CONSTRUCTION_LOG_TABLE)
                        && !columnExists(connection, PILE_CONSTRUCTION_LOG_TABLE, PILE_CONSTRUCTION_LOG_PLANNED_START_DATE_COLUMN)
        );
        applyIfNeeded(
                connection,
                BACKFILL_ACTUAL_DATES_FROM_POURING_DATE_SCRIPT,
                () -> tableExists(connection, PILE_CONSTRUCTION_LOG_TABLE)
                        && queryReturnsRows(connection,
                        "SELECT 1 FROM pile_construction_log " +
                                "WHERE pouring_date IS NOT NULL " +
                                "AND (actual_start_date IS NULL OR actual_end_date IS NULL) LIMIT 1")
        );
        applyIfNeeded(
                connection,
                SYNC_PILE_CONSTRUCTION_LOG_STATUS_SCRIPT,
                () -> tableExists(connection, PILE_CONSTRUCTION_LOG_TABLE)
                        && queryReturnsRows(connection,
                        "SELECT 1 FROM pile_construction_log " +
                                "WHERE COALESCE(status, '') <> " +
                                "CASE " +
                                "WHEN actual_end_date IS NOT NULL THEN '已完成' " +
                                "WHEN actual_start_date IS NOT NULL THEN '施工中' " +
                                "ELSE '未开始' END LIMIT 1")
        );
        applyIfNeeded(
                connection,
                DROP_LEGACY_PROJECT_SCHEDULE_SCRIPT,
                () -> tableExists(connection, LEGACY_PROJECT_SCHEDULE_TABLE)
        );
    }

    private void applyIfNeeded(
            Connection connection,
            String scriptName,
            SqlCheck condition
    ) throws SQLException, IOException {
        if (!condition.get()) {
            return;
        }
        executeScript(connection, scriptName);
    }

    private boolean tableExists(Connection connection, String tableName) throws SQLException {
        DatabaseMetaData metaData = connection.getMetaData();
        try (ResultSet tables = metaData.getTables(connection.getCatalog(), null, tableName, new String[]{"TABLE"})) {
            return tables.next();
        }
    }

    private boolean columnExists(Connection connection, String tableName, String columnName) throws SQLException {
        DatabaseMetaData metaData = connection.getMetaData();
        try (ResultSet columns = metaData.getColumns(connection.getCatalog(), null, tableName, columnName)) {
            return columns.next();
        }
    }

    private boolean queryReturnsRows(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            return resultSet.next();
        }
    }

    private void executeScript(Connection connection, String scriptName) throws SQLException, IOException {
        Map<String, Resource> scripts = loadScripts();
        Resource script = scripts.get(scriptName);
        if (script == null) {
            throw new IllegalStateException("Schema script not found: " + scriptName);
        }

        log.info("Applying MySQL schema script {}", scriptName);
        ScriptUtils.executeSqlScript(connection, new EncodedResource(script, StandardCharsets.UTF_8));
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
