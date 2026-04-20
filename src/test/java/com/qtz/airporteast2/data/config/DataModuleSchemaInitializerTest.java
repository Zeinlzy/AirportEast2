package com.qtz.airporteast2.data.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DataModuleSchemaInitializerTest {

    @Test
    void initializesMissingTablesAndDropsLegacyProjectScheduleTable() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        Statement statement = mock(Statement.class);
        ResourcePatternResolver resolver = mock(ResourcePatternResolver.class);

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(connection.getCatalog()).thenReturn("airporteast2");
        when(connection.createStatement()).thenReturn(statement);
        when(statement.execute(anyString())).thenReturn(true);

        ResultSet missingHub = tableResultSet(false);
        ResultSet missingControl = tableResultSet(false);
        ResultSet missingPile = tableResultSet(false);
        ResultSet missingPileAgain = tableResultSet(false);
        ResultSet existingLegacy = tableResultSet(true);

        when(metaData.getTables(eq("airporteast2"), isNull(), eq("hub_control_point_result"), any(String[].class))).thenReturn(missingHub);
        when(metaData.getTables(eq("airporteast2"), isNull(), eq("control_points_config"), any(String[].class))).thenReturn(missingControl);
        when(metaData.getTables(eq("airporteast2"), isNull(), eq("pile_construction_log"), any(String[].class))).thenReturn(missingPile, missingPileAgain);
        when(metaData.getTables(eq("airporteast2"), isNull(), eq("project_schedule"), any(String[].class))).thenReturn(existingLegacy);

        when(resolver.getResources("classpath*:db/mysql/V*.sql")).thenReturn(new Resource[]{
                namedScript("V4__create_hub_control_point_result.sql", "CREATE TABLE IF NOT EXISTS hub_control_point_result (id INT PRIMARY KEY);"),
                namedScript("V5__create_control_points_config.sql", "CREATE TABLE IF NOT EXISTS control_points_config (id BIGINT PRIMARY KEY, data_json LONGTEXT NOT NULL);"),
                namedScript("V6__create_pile_construction_log.sql", "CREATE TABLE IF NOT EXISTS pile_construction_log (id INT PRIMARY KEY);"),
                namedScript("V8__alter_pile_construction_log_add_schedule_columns.sql", "ALTER TABLE pile_construction_log ADD COLUMN planned_start_date DATE NULL;"),
                namedScript("V7__drop_project_schedule.sql", "DROP TABLE IF EXISTS project_schedule;")
        });

        DataModuleSchemaInitializer initializer = new DataModuleSchemaInitializer(dataSource, new DataModuleDataSourceProperties(), resolver);
        initializer.run(mock(ApplicationArguments.class));

        verify(statement, atLeastOnce()).execute(contains("CREATE TABLE IF NOT EXISTS hub_control_point_result"));
        verify(statement, atLeastOnce()).execute(contains("CREATE TABLE IF NOT EXISTS control_points_config"));
        verify(statement, atLeastOnce()).execute(contains("CREATE TABLE IF NOT EXISTS pile_construction_log"));
        verify(statement, atLeastOnce()).execute(contains("DROP TABLE IF EXISTS project_schedule"));
    }

    @Test
    void skipsSchemaWorkWhenTargetTablesExistAndLegacyTableIsGone() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        ResourcePatternResolver resolver = mock(ResourcePatternResolver.class);

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(connection.getCatalog()).thenReturn("airporteast2");

        ResultSet existingHub = tableResultSet(true);
        ResultSet existingControl = tableResultSet(true);
        ResultSet existingPile = tableResultSet(true);
        ResultSet existingPileAgain = tableResultSet(true);
        ResultSet plannedStartExists = tableResultSet(true);
        ResultSet noLegacy = tableResultSet(false);

        when(metaData.getTables(eq("airporteast2"), isNull(), eq("hub_control_point_result"), any(String[].class))).thenReturn(existingHub);
        when(metaData.getTables(eq("airporteast2"), isNull(), eq("control_points_config"), any(String[].class))).thenReturn(existingControl);
        when(metaData.getTables(eq("airporteast2"), isNull(), eq("pile_construction_log"), any(String[].class))).thenReturn(existingPile, existingPileAgain);
        when(metaData.getColumns(eq("airporteast2"), isNull(), eq("pile_construction_log"), eq("planned_start_date"))).thenReturn(plannedStartExists);
        when(metaData.getTables(eq("airporteast2"), isNull(), eq("project_schedule"), any(String[].class))).thenReturn(noLegacy);

        DataModuleSchemaInitializer initializer = new DataModuleSchemaInitializer(dataSource, new DataModuleDataSourceProperties(), resolver);
        initializer.run(mock(ApplicationArguments.class));

        verify(resolver, never()).getResources(anyString());
        verify(connection, never()).createStatement();
    }

    private ResultSet tableResultSet(boolean exists) throws Exception {
        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.next()).thenReturn(exists, false);
        return resultSet;
    }

    private Resource namedScript(String filename, String sql) {
        return new ByteArrayResource(sql.getBytes(StandardCharsets.UTF_8)) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
    }
}