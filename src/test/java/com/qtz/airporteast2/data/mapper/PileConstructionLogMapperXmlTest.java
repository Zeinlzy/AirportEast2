package com.qtz.airporteast2.data.mapper;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PileConstructionLogMapperXmlTest {

    @Test
    void scheduleUpsertKeepsExistingActualDatesWhenImportedDatesAreBlank() throws IOException {
        String mapperXml = readMapperXml();

        assertTrue(
                mapperXml.contains("actual_start_date = COALESCE(VALUES(actual_start_date), actual_start_date)"),
                "project schedule upsert should preserve existing actual_start_date when import value is null"
        );
        assertTrue(
                mapperXml.contains("actual_end_date = COALESCE(VALUES(actual_end_date), actual_end_date)"),
                "project schedule upsert should preserve existing actual_end_date when import value is null"
        );
    }

    @Test
    void upsertsDeriveStatusFromMergedActualDates() throws IOException {
        String mapperXml = readMapperXml();
        String mergedStatusSql = """
                status = CASE
                                WHEN COALESCE(VALUES(actual_end_date), actual_end_date) IS NOT NULL THEN '\u5df2\u5b8c\u6210'
                                WHEN COALESCE(VALUES(actual_start_date), actual_start_date) IS NOT NULL THEN '\u65bd\u5de5\u4e2d'
                                ELSE '\u672a\u5f00\u59cb'
                            END
                """.stripIndent().trim();

        int firstIndex = mapperXml.indexOf(mergedStatusSql);
        int secondIndex = mapperXml.indexOf(mergedStatusSql, firstIndex + 1);

        assertTrue(firstIndex >= 0, "upsert statements should derive status from merged actual dates");
        assertTrue(secondIndex >= 0, "both import upsert statements should derive status from merged actual dates");
    }

    private String readMapperXml() throws IOException {
        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream("mapper/PileConstructionLogMapper.xml")) {
            if (inputStream == null) {
                throw new IOException("mapper/PileConstructionLogMapper.xml not found");
            }
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
