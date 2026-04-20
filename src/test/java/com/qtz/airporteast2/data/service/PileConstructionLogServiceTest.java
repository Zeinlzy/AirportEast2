package com.qtz.airporteast2.data.service;

import com.qtz.airporteast2.data.exception.DataModuleException;
import com.qtz.airporteast2.data.mapper.PileConstructionLogMapper;
import com.qtz.airporteast2.data.model.PileConstructionLogRecord;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PileConstructionLogServiceTest {

    @Test
    void skipsContinuationHeaderRowsBeforeImportingPileData() throws IOException {
        PileConstructionLogMapper mapper = mock(PileConstructionLogMapper.class);
        PileConstructionLogService service = new PileConstructionLogService(mapper);
        when(mapper.batchUpsertPileDetails(any())).thenReturn(1);

        PileConstructionLogService.ImportResult result = service.importExcel(mockPileExcelFileWithContinuationHeader());
        ArgumentCaptor<List<PileConstructionLogRecord>> captor = ArgumentCaptor.forClass(List.class);

        verify(mapper).batchUpsertPileDetails(captor.capture());
        verify(mapper, never()).batchUpsertSchedule(any());

        assertEquals(1, result.importedRows());
        assertEquals(1, result.totalRows());
        assertEquals(1, result.skippedRows());
        assertEquals(0, result.failedRows());
        assertTrue(result.errors().isEmpty());

        PileConstructionLogRecord record = captor.getValue().get(0);
        assertEquals("Z445", record.getPileNumber());
        assertBigDecimalEquals("2.45", record.getDesignedPileTopElevation());
        assertBigDecimalEquals("16.45", record.getDesignedPileLength());
        assertBigDecimalEquals("8.4152", record.getDesignedVolume());
        assertBigDecimalEquals("18.62", record.getHoleDepth());
        assertBigDecimalEquals("0.35", record.getActualOverpourHeight());
        assertEquals(LocalDate.of(2026, 3, 7), record.getPouringDate());
        assertEquals(LocalDate.of(2026, 3, 7), record.getActualStartDate());
        assertEquals(LocalDate.of(2026, 3, 7), record.getActualEndDate());
        assertEquals("已完成", record.getStatus());
        assertEquals(LocalTime.of(14, 42), record.getStartTime());
        assertEquals(LocalTime.of(15, 5), record.getEndTime());
    }

    @Test
    void importsProjectScheduleTemplateIntoMergedTable() throws IOException {
        PileConstructionLogMapper mapper = mock(PileConstructionLogMapper.class);
        PileConstructionLogService service = new PileConstructionLogService(mapper);
        when(mapper.batchUpsertSchedule(any())).thenReturn(1);

        PileConstructionLogService.ImportResult result = service.importExcel(mockProjectScheduleExcelFile());
        ArgumentCaptor<List<PileConstructionLogRecord>> captor = ArgumentCaptor.forClass(List.class);

        verify(mapper).batchUpsertSchedule(captor.capture());
        verify(mapper, never()).batchUpsertPileDetails(any());

        assertEquals(1, result.importedRows());
        assertEquals(1, result.totalRows());
        assertEquals(0, result.skippedRows());
        assertEquals(0, result.failedRows());

        PileConstructionLogRecord record = captor.getValue().get(0);
        assertEquals("Z445", record.getPileNumber());
        assertEquals(LocalDate.of(2026, 3, 1), record.getPlannedStartDate());
        assertEquals(LocalDate.of(2026, 3, 15), record.getPlannedEndDate());
        assertEquals(LocalDate.of(2026, 3, 3), record.getActualStartDate());
        assertEquals(LocalDate.of(2026, 3, 16), record.getActualEndDate());
        assertEquals("已完成", record.getStatus());
    }

    @Test
    void importsNumericTimeCellsWithoutHistoricalTimezoneShift() throws IOException {
        TimeZone originalTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
        try {
            PileConstructionLogMapper mapper = mock(PileConstructionLogMapper.class);
            PileConstructionLogService service = new PileConstructionLogService(mapper);
            when(mapper.batchUpsertPileDetails(any())).thenReturn(1);

            service.importExcel(mockPileExcelFileWithNumericTimeCells());
            ArgumentCaptor<List<PileConstructionLogRecord>> captor = ArgumentCaptor.forClass(List.class);

            verify(mapper).batchUpsertPileDetails(captor.capture());

            PileConstructionLogRecord record = captor.getValue().get(0);
            assertEquals("Z421", record.getPileNumber());
            assertEquals(LocalDate.of(2026, 4, 7), record.getPouringDate());
            assertEquals(LocalTime.of(17, 52), record.getStartTime());
            assertEquals(LocalTime.of(18, 20), record.getEndTime());
        } finally {
            TimeZone.setDefault(originalTimeZone);
        }
    }

    @Test
    void rejectsDuplicateModelIdsInProjectScheduleTemplate() throws IOException {
        PileConstructionLogMapper mapper = mock(PileConstructionLogMapper.class);
        PileConstructionLogService service = new PileConstructionLogService(mapper);

        DataModuleException exception = assertThrows(
                DataModuleException.class,
                () -> service.importExcel(mockDuplicateProjectScheduleExcelFile())
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("Duplicate pile/model IDs found in project schedule template", exception.getMessage());
        verify(mapper, never()).batchUpsertSchedule(any());
        verify(mapper, never()).batchUpsertPileDetails(any());
    }

    @Test
    void updateByPileNumberKeepsExistingValuesForFieldsOmittedFromRequest() {
        PileConstructionLogMapper mapper = mock(PileConstructionLogMapper.class);
        PileConstructionLogService service = new PileConstructionLogService(mapper);
        PileConstructionLogRecord existing = buildExistingRecord();
        PileConstructionLogRecord request = new PileConstructionLogRecord();
        request.setPileNumber("Z445");
        request.setConcreteGrade("C35");
        request.setActualPouredVolume(new BigDecimal("9.20"));

        when(mapper.findByPileNumber("Z445")).thenReturn(existing);
        when(mapper.updateById(any())).thenReturn(1);

        PileConstructionLogRecord updated = service.updateByPileNumber(request);
        ArgumentCaptor<PileConstructionLogRecord> captor = ArgumentCaptor.forClass(PileConstructionLogRecord.class);

        verify(mapper).updateById(captor.capture());

        PileConstructionLogRecord saved = captor.getValue();
        assertEquals(existing.getId(), saved.getId());
        assertEquals("Z445", saved.getPileNumber());
        assertEquals("C35", saved.getConcreteGrade());
        assertBigDecimalEquals("9.20", saved.getActualPouredVolume());
        assertEquals(existing.getPlannedStartDate(), saved.getPlannedStartDate());
        assertEquals(existing.getPlannedEndDate(), saved.getPlannedEndDate());
        assertEquals(existing.getActualStartDate(), saved.getActualStartDate());
        assertEquals(existing.getActualEndDate(), saved.getActualEndDate());
        assertEquals(existing.getStatus(), saved.getStatus());
        assertBigDecimalEquals("2.45", saved.getDesignedPileTopElevation());
        assertEquals(existing.getRemarks(), saved.getRemarks());

        assertEquals(saved.getConcreteGrade(), updated.getConcreteGrade());
        assertEquals(saved.getStatus(), updated.getStatus());
    }

    @Test
    void createDerivesStatusFromActualDatesEvenWhenRequestProvidesConflictingStatus() {
        PileConstructionLogMapper mapper = mock(PileConstructionLogMapper.class);
        PileConstructionLogService service = new PileConstructionLogService(mapper);
        PileConstructionLogRecord request = new PileConstructionLogRecord();
        request.setPileNumber("Z500");
        request.setStatus("施工中");

        when(mapper.findByPileNumber("Z500")).thenReturn(null);

        service.create(request);
        ArgumentCaptor<PileConstructionLogRecord> captor = ArgumentCaptor.forClass(PileConstructionLogRecord.class);

        verify(mapper).insert(captor.capture());
        assertEquals("未开始", captor.getValue().getStatus());
    }

    @Test
    void findByPileNumberRecalculatesLegacyStatusFromActualDates() {
        PileConstructionLogMapper mapper = mock(PileConstructionLogMapper.class);
        PileConstructionLogService service = new PileConstructionLogService(mapper);
        PileConstructionLogRecord existing = buildExistingRecord();
        existing.setActualStartDate(null);
        existing.setActualEndDate(null);
        existing.setStatus("施工中");

        when(mapper.findByPileNumber("Z445")).thenReturn(existing);

        PileConstructionLogRecord result = service.findByPileNumber("Z445");

        assertEquals("未开始", result.getStatus());
    }

    @Test
    void updateByPileNumberRecalculatesStatusInsteadOfKeepingLegacyStatus() {
        PileConstructionLogMapper mapper = mock(PileConstructionLogMapper.class);
        PileConstructionLogService service = new PileConstructionLogService(mapper);
        PileConstructionLogRecord existing = buildExistingRecord();
        existing.setActualStartDate(null);
        existing.setActualEndDate(null);
        existing.setStatus("施工中");

        PileConstructionLogRecord request = new PileConstructionLogRecord();
        request.setPileNumber("Z445");
        request.setRemarks("updated");

        when(mapper.findByPileNumber("Z445")).thenReturn(existing);
        when(mapper.updateById(any())).thenReturn(1);

        PileConstructionLogRecord updated = service.updateByPileNumber(request);
        ArgumentCaptor<PileConstructionLogRecord> captor = ArgumentCaptor.forClass(PileConstructionLogRecord.class);

        verify(mapper).updateById(captor.capture());
        assertEquals("未开始", captor.getValue().getStatus());
        assertEquals("未开始", updated.getStatus());
    }

    private MockMultipartFile mockPileExcelFileWithContinuationHeader() throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("pile-log");
            createRow(sheet, 0, "航站四路-首开段-桩基施工台账");
            createRow(sheet, 1, "序号", "桩号", "设计参数", "", "", "", "", "", "", "", "", "", "", "", "", "", "浇筑日期", "", "", "特殊情况", "值班人员", "备注");
            createRow(sheet, 2, "", "", "设计桩顶标高", "设计桩底标高", "设计桩长", "超灌高度", "设计方量（含超灌）", "混凝土标号", "原地面标高", "护筒顶标高", "孔深", "实测孔深", "报料方量", "实际浇筑方量", "实际桩顶标高（含超灌）", "实际超灌高度", "浇筑日期");
            createRow(sheet, 3, "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "日期", "开始时间", "结束时间");
            createRow(sheet, 4, "1", "Z445", "2.450", "-14.000", "", "0.300", "", "C30 P6 水下", "4.250", "4.620", "", "18.700", "8.500", "9.000", "2.800", "", "2026.3.7", "14:42:00", "15:05:00", "无", "陈逸同");
            Row dataRow = sheet.getRow(4);
            dataRow.getCell(4).setCellFormula("C5-D5");
            dataRow.getCell(6).setCellFormula("(E5+F5)*0.4*0.4*3.14");
            dataRow.getCell(10).setCellFormula("J5-D5");
            dataRow.getCell(15).setCellFormula("O5-C5");
            workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
            workbook.write(output);
            return new MockMultipartFile("file", "pile-log.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile mockProjectScheduleExcelFile() throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("schedule");
            createRow(sheet, 0, "模型ID", "计划开始时间", "计划完成时间", "实际开始时间", "实际结束时间");
            createRow(sheet, 1, "Z445", "2026-03-01", "2026-03-15", "2026-03-03", "2026-03-16");
            workbook.write(output);
            return new MockMultipartFile("file", "schedule.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile mockDuplicateProjectScheduleExcelFile() throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("schedule");
            createRow(sheet, 0, "模型ID", "计划开始时间", "计划完成时间");
            createRow(sheet, 1, "Z445", "2026-03-01", "2026-03-15");
            createRow(sheet, 2, "Z445", "2026-03-02", "2026-03-20");
            workbook.write(output);
            return new MockMultipartFile("file", "schedule-dup.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile mockPileExcelFileWithNumericTimeCells() throws IOException {
        MockMultipartFile template = mockPileExcelFileWithContinuationHeader();
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(template.getBytes()));
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Row dataRow = workbook.getSheetAt(0).getRow(4);
            dataRow.getCell(1).setCellValue("Z421");
            dataRow.getCell(16).setCellValue("2026.4.7");

            var timeStyle = workbook.createCellStyle();
            timeStyle.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("h:mm"));

            dataRow.getCell(17).setCellValue(0.744444444444444d);
            dataRow.getCell(17).setCellStyle(timeStyle);
            dataRow.getCell(18).setCellValue(0.763888888888889d);
            dataRow.getCell(18).setCellStyle(timeStyle);

            workbook.write(output);
            return new MockMultipartFile("file", "pile-log-numeric-time.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private void createRow(org.apache.poi.ss.usermodel.Sheet sheet, int rowIndex, String... values) {
        Row row = sheet.createRow(rowIndex);
        for (int i = 0; i < values.length; i++) {
            row.createCell(i).setCellValue(values[i]);
        }
    }

    private PileConstructionLogRecord buildExistingRecord() {
        PileConstructionLogRecord record = new PileConstructionLogRecord();
        record.setId(7);
        record.setPileNumber("Z445");
        record.setPlannedStartDate(LocalDate.of(2026, 3, 1));
        record.setPlannedEndDate(LocalDate.of(2026, 3, 15));
        record.setActualStartDate(LocalDate.of(2026, 3, 3));
        record.setActualEndDate(LocalDate.of(2026, 3, 16));
        record.setStatus("已完成");
        record.setDesignedPileTopElevation(new BigDecimal("2.45"));
        record.setDesignedPileBottomElevation(new BigDecimal("-14"));
        record.setDesignedPileLength(new BigDecimal("16.45"));
        record.setOverpourHeight(new BigDecimal("0.30"));
        record.setDesignedVolume(new BigDecimal("8.4152"));
        record.setConcreteGrade("C30");
        record.setOriginalGroundElevation(new BigDecimal("4.25"));
        record.setCasingTopElevation(new BigDecimal("4.62"));
        record.setHoleDepth(new BigDecimal("18.62"));
        record.setActualHoleDepth(new BigDecimal("18.70"));
        record.setReportedVolume(new BigDecimal("8.50"));
        record.setActualPouredVolume(new BigDecimal("9.00"));
        record.setActualPileTopElevation(new BigDecimal("2.80"));
        record.setActualOverpourHeight(new BigDecimal("0.35"));
        record.setPouringDate(LocalDate.of(2026, 3, 7));
        record.setStartTime(LocalTime.of(14, 42));
        record.setEndTime(LocalTime.of(15, 5));
        record.setSpecialSituation("无");
        record.setDutyPerson("陈逸同");
        record.setRemarks("原备注");
        return record;
    }

    private void assertBigDecimalEquals(String expected, BigDecimal actual) {
        assertEquals(Double.parseDouble(expected), actual.doubleValue(), 0.000001d);
    }
}
