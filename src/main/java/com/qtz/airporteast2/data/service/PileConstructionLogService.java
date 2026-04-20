package com.qtz.airporteast2.data.service;

import com.qtz.airporteast2.data.exception.DataModuleException;
import com.qtz.airporteast2.data.mapper.PileConstructionLogMapper;
import com.qtz.airporteast2.data.model.PileConstructionLogRecord;
import io.swagger.v3.oas.annotations.media.Schema;
import org.apache.poi.ss.usermodel.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

@Service
@ConditionalOnExpression(
        "'${data.module.enabled:true}' == 'true' " +
                "and T(org.springframework.util.StringUtils).hasText('${data.module.datasource.url:}')"
)
public class PileConstructionLogService {

    private static final int MAX_IMPORT_ROWS = 5000;
    private static final String STATUS_COMPLETED = "\u5df2\u5b8c\u6210";
    private static final String STATUS_IN_PROGRESS = "\u65bd\u5de5\u4e2d";
    private static final String STATUS_PENDING = "\u672a\u5f00\u59cb";
    private static final String HEADER_MODEL_ID = "\u6a21\u578bID";
    private static final String HEADER_PLANNED_START = "\u8ba1\u5212\u5f00\u59cb\u65f6\u95f4";
    private static final String HEADER_PLANNED_END = "\u8ba1\u5212\u5b8c\u6210\u65f6\u95f4";
    private static final String HEADER_ACTUAL_START = "\u5b9e\u9645\u5f00\u59cb\u65f6\u95f4";
    private static final String HEADER_ACTUAL_END = "\u5b9e\u9645\u7ed3\u675f\u65f6\u95f4";

    private static final Set<String> KNOWN_DETAIL_HEADERS = Set.of(
            "\u8bbe\u8ba1\u6869\u9876\u6807\u9ad8", "\u8bbe\u8ba1\u6869\u5e95\u6807\u9ad8", "\u8bbe\u8ba1\u6869\u957f",
            "\u8d85\u704c\u9ad8\u5ea6", "\u6df7\u51dd\u571f\u6807\u53f7", "\u539f\u5730\u9762\u6807\u9ad8",
            "\u62a4\u7b52\u9876\u6807\u9ad8", "\u5b54\u6df1", "\u5b9e\u6d4b\u5b54\u6df1",
            "\u62a5\u6599\u65b9\u91cf", "\u5b9e\u9645\u6d47\u7b51\u65b9\u91cf", "\u5b9e\u9645\u8d85\u704c\u9ad8\u5ea6", "\u503c\u73ed\u4eba\u5458"
    );


    private static final List<DateTimeFormatter> DATE_FORMATTERS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("yyyy-M-d"),
            DateTimeFormatter.ofPattern("yyyy/M/d"),
            DateTimeFormatter.ofPattern("yyyy.M.d"),
            DateTimeFormatter.ofPattern("yyyyMMdd")
    );

    private final DataFormatter dataFormatter = new DataFormatter(Locale.SIMPLIFIED_CHINESE);
    private final PileConstructionLogMapper pileConstructionLogMapper;

    public PileConstructionLogService(PileConstructionLogMapper pileConstructionLogMapper) {
        this.pileConstructionLogMapper = pileConstructionLogMapper;
    }

    @Transactional(transactionManager = "dataModuleTransactionManager", rollbackFor = Exception.class)
    public ImportResult importExcel(MultipartFile file) throws IOException {
        validateFile(file);
        try (InputStream inputStream = file.getInputStream(); Workbook workbook = WorkbookFactory.create(inputStream)) {
            ParsedSheet parsed = parseWorkbook(workbook);
            if (!parsed.records().isEmpty()) {
                if (parsed.template() == ImportTemplate.PILE_LOG) {
                    pileConstructionLogMapper.batchUpsertPileDetails(parsed.records());
                } else {
                    pileConstructionLogMapper.batchUpsertSchedule(parsed.records());
                }
            }
            return new ImportResult(parsed.records().size(), parsed.totalRows(), parsed.skippedRows(), parsed.failedRows(), parsed.errors());
        } catch (DataModuleException ex) {
            throw ex;
        } catch (Exception ex) {
            throw DataModuleException.badRequest(
                    "DATA_PILE_IMPORT_PARSE_FAILED",
                    "Failed to parse Excel file",
                    List.of("The uploaded file could not be recognized as a supported template"),
                    "Please upload either the project schedule template or the pile log template",
                    ex
            );
        }
    }

    private ParsedSheet parseWorkbook(Workbook workbook) {
        if (workbook.getNumberOfSheets() == 0) {
            throw DataModuleException.badRequest(
                    "DATA_PILE_IMPORT_NO_SHEET",
                    "No worksheet found in Excel file",
                    List.of("Please make sure the workbook contains at least one sheet"),
                    "Use a supported template and try again"
            );
        }
        Sheet sheet = workbook.getSheetAt(0);
        Row scheduleHeaderRow = findProjectScheduleHeaderRow(sheet);
        if (scheduleHeaderRow != null) return parseProjectScheduleSheet(sheet, scheduleHeaderRow);
        Row pileHeaderRow = findDetailHeaderRow(sheet);
        if (pileHeaderRow != null) return parsePileSheet(sheet, pileHeaderRow);
        throw DataModuleException.badRequest(
                "DATA_PILE_IMPORT_TEMPLATE_UNSUPPORTED",
                "Unsupported Excel template",
                List.of("Supported templates: project schedule, pile construction log"),
                "Please verify the frontend uploads one of the supported templates"
        );
    }

    private ParsedSheet parsePileSheet(Sheet sheet, Row headerRow) {
        HeaderIndexes indexes = resolveHeaderIndexes(sheet, headerRow);
        List<PileConstructionLogRecord> records = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        int skippedRows = 0;
        int failedRows = 0;
        int totalRows = 0;

        for (int rowIndex = headerRow.getRowNum() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (isRowEmpty(row)) { skippedRows++; continue; }
            if (isHeaderContinuationRow(row, indexes)) { skippedRows++; continue; }
            totalRows++;
            assertRowLimit(totalRows);
            try {
                PileConstructionLogRecord record = new PileConstructionLogRecord();
                record.setPileNumber(readRequiredString(row, indexes.pileNumberIndex(), "Pile number"));
                record.setDesignedPileTopElevation(readOptionalBigDecimal(row, indexes.designedPileTopElevationIndex()));
                record.setDesignedPileBottomElevation(readOptionalBigDecimal(row, indexes.designedPileBottomElevationIndex()));
                record.setDesignedPileLength(readOptionalBigDecimal(row, indexes.designedPileLengthIndex()));
                record.setOverpourHeight(readOptionalBigDecimal(row, indexes.overpourHeightIndex()));
                record.setDesignedVolume(readOptionalBigDecimal(row, indexes.designedVolumeIndex()));
                record.setConcreteGrade(readOptionalString(row, indexes.concreteGradeIndex()));
                record.setOriginalGroundElevation(readOptionalBigDecimal(row, indexes.originalGroundElevationIndex()));
                record.setCasingTopElevation(readOptionalBigDecimal(row, indexes.casingTopElevationIndex()));
                record.setHoleDepth(readOptionalBigDecimal(row, indexes.holeDepthIndex()));
                record.setActualHoleDepth(readOptionalBigDecimal(row, indexes.actualHoleDepthIndex()));
                record.setReportedVolume(readOptionalBigDecimal(row, indexes.reportedVolumeIndex()));
                record.setActualPouredVolume(readOptionalBigDecimal(row, indexes.actualPouredVolumeIndex()));
                record.setActualPileTopElevation(readOptionalBigDecimal(row, indexes.actualPileTopElevationIndex()));
                record.setActualOverpourHeight(readOptionalBigDecimal(row, indexes.actualOverpourHeightIndex()));
                record.setPouringDate(readOptionalDate(row, indexes.pouringDateIndex()));
                if (record.getPouringDate() != null) {
                    record.setActualStartDate(record.getPouringDate());
                    record.setActualEndDate(record.getPouringDate());
                }
                syncDerivedStatus(record);
                record.setStartTime(readOptionalTime(row, indexes.startTimeIndex()));
                record.setEndTime(readOptionalTime(row, indexes.endTimeIndex()));
                record.setSpecialSituation(readOptionalString(row, indexes.specialSituationIndex()));
                record.setDutyPerson(readOptionalString(row, indexes.dutyPersonIndex()));
                record.setRemarks(readOptionalString(row, indexes.remarksIndex()));
                records.add(record);
            } catch (IllegalArgumentException ex) {
                failedRows++;
                errors.add(String.format(Locale.ROOT, "Row %d: %s", rowIndex + 1, ex.getMessage()));
            }
        }
        return new ParsedSheet(ImportTemplate.PILE_LOG, records, totalRows, skippedRows, failedRows, errors);
    }

    private ParsedSheet parseProjectScheduleSheet(Sheet sheet, Row headerRow) {
        ScheduleHeaderIndexes indexes = resolveScheduleHeaderIndexes(headerRow);
        List<PileConstructionLogRecord> records = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Map<String, List<Integer>> duplicateRows = new LinkedHashMap<>();
        int skippedRows = 0;
        int failedRows = 0;
        int totalRows = 0;

        for (int rowIndex = headerRow.getRowNum() + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (isRowEmpty(row)) { skippedRows++; continue; }
            totalRows++;
            assertRowLimit(totalRows);
            try {
                String pileNumber = readRequiredString(row, indexes.modelIdIndex(), "Model ID");
                LocalDate plannedStartDate = readRequiredDate(row, indexes.plannedStartIndex(), "Planned start date");
                LocalDate plannedEndDate = readRequiredDate(row, indexes.plannedEndIndex(), "Planned end date");
                LocalDate actualStartDate = readOptionalDate(row, indexes.actualStartIndex());
                LocalDate actualEndDate = readOptionalDate(row, indexes.actualEndIndex());
                validateScheduleDates(pileNumber, plannedStartDate, plannedEndDate, actualStartDate, actualEndDate);

                PileConstructionLogRecord record = new PileConstructionLogRecord();
                record.setPileNumber(pileNumber);
                record.setPlannedStartDate(plannedStartDate);
                record.setPlannedEndDate(plannedEndDate);
                record.setActualStartDate(actualStartDate);
                record.setActualEndDate(actualEndDate);
                record.setStatus(calculateStatus(actualStartDate, actualEndDate));
                records.add(record);
                duplicateRows.computeIfAbsent(pileNumber, key -> new ArrayList<>()).add(rowIndex + 1);
            } catch (IllegalArgumentException ex) {
                failedRows++;
                errors.add(String.format(Locale.ROOT, "Row %d: %s", rowIndex + 1, ex.getMessage()));
            }
        }

        List<String> duplicates = duplicateRows.entrySet().stream()
                .filter(entry -> entry.getValue().size() > 1)
                .map(entry -> String.format(Locale.ROOT, "Pile/model %s duplicated at rows %s", entry.getKey(), entry.getValue().stream().map(String::valueOf).collect(Collectors.joining(", "))))
                .toList();
        if (!duplicates.isEmpty()) {
            throw DataModuleException.conflict(
                    "DATA_PILE_IMPORT_DUPLICATE_MODEL_ID",
                    "Duplicate pile/model IDs found in project schedule template",
                    duplicates,
                    "Remove duplicates and import again"
            );
        }
        return new ParsedSheet(ImportTemplate.PROJECT_SCHEDULE, records, totalRows, skippedRows, failedRows, errors);
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw DataModuleException.badRequest(
                    "DATA_PILE_IMPORT_FILE_EMPTY",
                    "Upload file cannot be empty",
                    List.of("Please select an .xls or .xlsx file"),
                    "Upload either the project schedule template or the pile log template"
            );
        }
        String filename = file.getOriginalFilename();
        if (filename == null || (!filename.toLowerCase(Locale.ROOT).endsWith(".xls") && !filename.toLowerCase(Locale.ROOT).endsWith(".xlsx"))) {
            throw DataModuleException.badRequest(
                    "DATA_PILE_IMPORT_FILE_TYPE_INVALID",
                    "Only .xls or .xlsx files are supported",
                    List.of("Current file: " + safeFileName(filename)),
                    "Save the file as an Excel workbook and try again"
            );
        }
    }

    public List<PileConstructionLogRecord> findAll() {
        return pileConstructionLogMapper.findAll().stream()
                .map(this::syncDerivedStatus)
                .toList();
    }

    public PileConstructionLogRecord findById(Integer id) {
        Integer normalizedId = normalizeId(id);
        PileConstructionLogRecord record = pileConstructionLogMapper.findById(normalizedId);
        if (record == null) throw recordNotFound(normalizedId);
        return syncDerivedStatus(record);
    }

    public PileConstructionLogRecord findByPileNumber(String pileNumber) {
        if (pileNumber == null || pileNumber.isBlank()) {
            throw DataModuleException.badRequest("DATA_PILE_NUMBER_REQUIRED", "Pile number cannot be blank", List.of("Provide a pile number to query"), "Example: Z445");
        }
        PileConstructionLogRecord record = pileConstructionLogMapper.findByPileNumber(pileNumber.trim());
        if (record == null) {
            throw DataModuleException.notFound("DATA_PILE_NOT_FOUND", "Pile construction log record not found", List.of("Pile number: " + pileNumber), "Verify the pile number and try again");
        }
        return syncDerivedStatus(record);
    }

    @Transactional(transactionManager = "dataModuleTransactionManager", rollbackFor = Exception.class)
    public PileConstructionLogRecord create(PileConstructionLogRecord record) {
        validateForCreate(record);
        assertPileNumberAvailable(record.getPileNumber(), null);
        syncDerivedStatus(record);
        pileConstructionLogMapper.insert(record);
        return record;
    }

    @Transactional(transactionManager = "dataModuleTransactionManager", rollbackFor = Exception.class)
    public PileConstructionLogRecord update(PileConstructionLogRecord request) {
        if (request == null) {
            throw DataModuleException.badRequest(
                    "DATA_PILE_REQUEST_REQUIRED",
                    "Request body is required",
                    List.of("Submit a pile construction log record with id"),
                    "Use a JSON request body"
            );
        }
        Integer normalizedId = normalizeId(request.getId());
        PileConstructionLogRecord existing = pileConstructionLogMapper.findById(normalizedId);
        if (existing == null) throw recordNotFound(normalizedId);
        if (request.getPileNumber() != null) {
            request.setPileNumber(request.getPileNumber().trim());
            assertPileNumberAvailable(request.getPileNumber(), normalizedId);
        } else {
            request.setPileNumber(existing.getPileNumber());
        }
        syncDerivedStatus(request);
        request.setId(normalizedId);
        int rows = pileConstructionLogMapper.updateById(request);
        if (rows == 0) throw recordNotFound(normalizedId);
        return request;
    }

    @Transactional(transactionManager = "dataModuleTransactionManager", rollbackFor = Exception.class)
    public PileConstructionLogRecord updateByPileNumber(PileConstructionLogRecord request) {
        validateForUpdateByPileNumber(request);
        String normalizedPileNumber = request.getPileNumber().trim();
        PileConstructionLogRecord existing = pileConstructionLogMapper.findByPileNumber(normalizedPileNumber);
        if (existing == null) {
            throw recordNotFoundByPileNumber(normalizedPileNumber);
        }
        PileConstructionLogRecord merged = mergeForUpdateByPileNumber(existing, request, normalizedPileNumber);
        int rows = pileConstructionLogMapper.updateById(merged);
        if (rows == 0) throw recordNotFound(existing.getId());
        return merged;
    }

    @Transactional(transactionManager = "dataModuleTransactionManager", rollbackFor = Exception.class)
    public void delete(Integer id) {
        Integer normalizedId = normalizeId(id);
        PileConstructionLogRecord existing = pileConstructionLogMapper.findById(normalizedId);
        if (existing == null) throw recordNotFound(normalizedId);
        int rows = pileConstructionLogMapper.deleteById(normalizedId);
        if (rows == 0) throw recordNotFound(normalizedId);
    }

    @Transactional(transactionManager = "dataModuleTransactionManager", rollbackFor = Exception.class)
    public void deleteByPileNumber(String pileNumber) {
        String normalizedPileNumber = normalizePileNumber(pileNumber);
        PileConstructionLogRecord existing = pileConstructionLogMapper.findByPileNumber(normalizedPileNumber);
        if (existing == null) throw recordNotFoundByPileNumber(normalizedPileNumber);
        int rows = pileConstructionLogMapper.deleteById(existing.getId());
        if (rows == 0) throw recordNotFound(existing.getId());
    }

    private Row findDetailHeaderRow(Sheet sheet) {
        int maxScan = Math.min(15, sheet.getLastRowNum());
        Row bestRow = null;
        int bestScore = 0;
        for (int i = 0; i <= maxScan; i++) {
            Row row = sheet.getRow(i);
            if (row == null || isRowEmpty(row)) continue;
            int matchCount = 0;
            for (Cell cell : row) {
                String val = dataFormatter.formatCellValue(cell).trim();
                if (val.isEmpty()) continue;
                for (String known : KNOWN_DETAIL_HEADERS) {
                    if (val.contains(known) || normalizeHeader(val).equals(normalizeHeader(known))) matchCount++;
                }
            }
            if (matchCount > bestScore) { bestScore = matchCount; bestRow = row; }
        }
        return bestScore >= 3 ? bestRow : null;
    }

    private Row findProjectScheduleHeaderRow(Sheet sheet) {
        int maxScan = Math.min(10, sheet.getLastRowNum());
        for (int i = 0; i <= maxScan; i++) {
            Row row = sheet.getRow(i);
            if (row == null || isRowEmpty(row)) continue;
            int score = 0;
            for (Cell cell : row) {
                String header = normalizeHeader(dataFormatter.formatCellValue(cell));
                if (header.equals(normalizeHeader(HEADER_MODEL_ID)) || header.equals(normalizeHeader("modelId"))) score++;
                else if (header.equals(normalizeHeader(HEADER_PLANNED_START))) score++;
                else if (header.equals(normalizeHeader(HEADER_PLANNED_END))) score++;
            }
            if (score >= 3) return row;
        }
        return null;
    }

    private Integer findPileNumberIndex(Sheet sheet, Row headerRow) {
        for (Cell cell : headerRow) {
            String val = dataFormatter.formatCellValue(cell).trim();
            if (val.contains("\u6869\u53f7")) return cell.getColumnIndex();
        }
        for (int i = headerRow.getRowNum() - 1; i >= 0; i--) {
            Row row = sheet.getRow(i);
            if (row == null) continue;
            for (Cell cell : row) {
                String val = dataFormatter.formatCellValue(cell).trim();
                if (val.contains("\u6869\u53f7")) return cell.getColumnIndex();
            }
        }
        return null;
    }

    private HeaderIndexes resolveHeaderIndexes(Sheet sheet, Row headerRow) {
        Map<String, Integer> indexes = new LinkedHashMap<>();
        int startRow = Math.max(0, headerRow.getRowNum() - 1);
        int endRow = Math.min(sheet.getLastRowNum(), headerRow.getRowNum() + 1);
        for (int rowIndex = startRow; rowIndex <= endRow; rowIndex++) {
            Row candidate = sheet.getRow(rowIndex);
            if (candidate == null) continue;
            for (Cell cell : candidate) {
                String header = normalizeHeader(dataFormatter.formatCellValue(cell));
                if (StringUtils.hasText(header)) indexes.putIfAbsent(header, cell.getColumnIndex());
            }
        }
        Integer pileNumberIdx = findPileNumberIndex(sheet, headerRow);
        if (pileNumberIdx == null) throw new IllegalArgumentException("Missing required column: pile number");
        return new HeaderIndexes(
                pileNumberIdx,
                findOptionalIndex(indexes, "\u8bbe\u8ba1\u6869\u9876\u6807\u9ad8"),
                findOptionalIndex(indexes, "\u8bbe\u8ba1\u6869\u5e95\u6807\u9ad8"),
                findOptionalIndex(indexes, "\u8bbe\u8ba1\u6869\u957f"),
                findOptionalIndex(indexes, "\u8d85\u704c\u9ad8\u5ea6"),
                findOptionalIndex(indexes, "\u8bbe\u8ba1\u65b9\u91cf", "\u8bbe\u8ba1\u65b9\u91cf\uff08\u542b\u8d85\u704c\uff09", "\u8bbe\u8ba1\u65b9\u91cf(\u542b\u8d85\u704c)"),
                findOptionalIndex(indexes, "\u6df7\u51dd\u571f\u6807\u53f7"),
                findOptionalIndex(indexes, "\u539f\u5730\u9762\u6807\u9ad8"),
                findOptionalIndex(indexes, "\u62a4\u7b52\u9876\u6807\u9ad8"),
                findOptionalIndex(indexes, "\u5b54\u6df1"),
                findOptionalIndex(indexes, "\u5b9e\u6d4b\u5b54\u6df1"),
                findOptionalIndex(indexes, "\u62a5\u6599\u65b9\u91cf"),
                findOptionalIndex(indexes, "\u5b9e\u9645\u6d47\u7b51\u65b9\u91cf"),
                findOptionalIndex(indexes, "\u5b9e\u9645\u6869\u9876\u6807\u9ad8", "\u5b9e\u9645\u6869\u9876\u6807\u9ad8\uff08\u542b\u8d85\u704c\uff09", "\u5b9e\u9645\u6869\u9876\u6807\u9ad8(\u542b\u8d85\u704c)"),
                findOptionalIndex(indexes, "\u5b9e\u9645\u8d85\u704c\u9ad8\u5ea6"),
                findOptionalIndex(indexes, "\u65e5\u671f", "\u6d47\u7b51\u65e5\u671f"),
                findOptionalIndex(indexes, "\u5f00\u59cb\u65f6\u95f4"),
                findOptionalIndex(indexes, "\u7ed3\u675f\u65f6\u95f4"),
                findOptionalIndex(indexes, "\u7279\u6b8a\u60c5\u51b5"),
                findOptionalIndex(indexes, "\u503c\u73ed\u4eba\u5458"),
                findOptionalIndex(indexes, "\u5907\u6ce8")
        );
    }

    private ScheduleHeaderIndexes resolveScheduleHeaderIndexes(Row headerRow) {
        Map<String, Integer> indexes = new LinkedHashMap<>();
        for (Cell cell : headerRow) {
            String header = normalizeHeader(dataFormatter.formatCellValue(cell));
            if (StringUtils.hasText(header)) indexes.put(header, cell.getColumnIndex());
        }
        return new ScheduleHeaderIndexes(
                findRequiredIndex(indexes, "Model ID", HEADER_MODEL_ID, "\u6a21\u578b\u7f16\u53f7", "modelid", "model_id", "model id"),
                findRequiredIndex(indexes, "Planned start date", HEADER_PLANNED_START, "\u8ba1\u5212\u5f00\u59cb\u65e5\u671f", "\u8ba1\u5212\u5f00\u5de5\u65f6\u95f4", "plannedstartdate", "planned_start_date"),
                findRequiredIndex(indexes, "Planned end date", HEADER_PLANNED_END, "\u8ba1\u5212\u5b8c\u6210\u65e5\u671f", "\u8ba1\u5212\u7ed3\u675f\u65f6\u95f4", "\u8ba1\u5212\u7ed3\u675f\u65e5\u671f", "plannedenddate", "planned_end_date"),
                findOptionalIndex(indexes, HEADER_ACTUAL_START, "\u5b9e\u9645\u5f00\u59cb\u65e5\u671f", "\u5b9e\u9645\u5f00\u5de5\u65f6\u95f4", "actualstartdate", "actual_start_date"),
                findOptionalIndex(indexes, HEADER_ACTUAL_END, "\u5b9e\u9645\u7ed3\u675f\u65e5\u671f", "\u5b9e\u9645\u5b8c\u6210\u65f6\u95f4", "actualenddate", "actual_end_date")
        );
    }

    private int findRequiredIndex(Map<String, Integer> indexes, String displayName, String... aliases) {
        Integer index = findOptionalIndex(indexes, aliases);
        if (index == null) throw new IllegalArgumentException("Missing required column: " + displayName);
        return index;
    }

    private Integer findOptionalIndex(Map<String, Integer> indexes, String... aliases) {
        for (String alias : aliases) {
            Integer index = indexes.get(normalizeHeader(alias));
            if (index != null) return index;
        }
        return null;
    }

    private void validateScheduleDates(String pileNumber, LocalDate plannedStartDate, LocalDate plannedEndDate, LocalDate actualStartDate, LocalDate actualEndDate) {
        if (plannedEndDate.isBefore(plannedStartDate)) throw new IllegalArgumentException("Planned end date cannot be earlier than planned start date");
        if (actualStartDate != null && actualEndDate != null && actualEndDate.isBefore(actualStartDate)) {
            throw new IllegalArgumentException("Actual end date cannot be earlier than actual start date for pile/model " + pileNumber);
        }
    }

    private String calculateStatus(LocalDate actualStartDate, LocalDate actualEndDate) {
        if (actualEndDate != null) return STATUS_COMPLETED;
        if (actualStartDate != null) return STATUS_IN_PROGRESS;
        return STATUS_PENDING;
    }

    private void assertRowLimit(int totalRows) {
        if (totalRows > MAX_IMPORT_ROWS) {
            throw DataModuleException.badRequest("DATA_PILE_IMPORT_ROW_LIMIT", "Too many non-empty rows in a single import", List.of("Current workbook exceeds the maximum supported row count"), "Split the Excel file and import in batches");
        }
    }

    private void validateForCreate(PileConstructionLogRecord record) {
        if (record == null) throw DataModuleException.badRequest("DATA_PILE_REQUEST_REQUIRED", "Request body is required", List.of("Submit a pile construction log record"), "Use a JSON request body");
        if (record.getPileNumber() == null || record.getPileNumber().isBlank()) throw DataModuleException.badRequest("DATA_PILE_NUMBER_REQUIRED", "Pile number cannot be blank", List.of("Fill in pileNumber in the request body"), "Example: {\"pileNumber\":\"Z445\"}");
        record.setPileNumber(record.getPileNumber().trim());
    }

    private void validateForUpdateByPileNumber(PileConstructionLogRecord record) {
        if (record == null) {
            throw DataModuleException.badRequest(
                    "DATA_PILE_REQUEST_REQUIRED",
                    "Request body is required",
                    List.of("Submit a pile construction log record with pileNumber"),
                    "Use a JSON request body"
            );
        }
        record.setPileNumber(normalizePileNumber(record.getPileNumber()));
    }

    private void assertPileNumberAvailable(String pileNumber, Integer currentId) {
        PileConstructionLogRecord existing = pileConstructionLogMapper.findByPileNumber(pileNumber);
        if (existing != null && !existing.getId().equals(currentId)) throw DataModuleException.conflict("DATA_PILE_NUMBER_DUPLICATE", "Pile number already exists", List.of("Pile number: " + pileNumber), "Change the pile number and try again");
    }

    private PileConstructionLogRecord mergeForUpdateByPileNumber(PileConstructionLogRecord existing,
                                                                 PileConstructionLogRecord request,
                                                                 String pileNumber) {
        PileConstructionLogRecord merged = new PileConstructionLogRecord();
        merged.setId(existing.getId());
        merged.setPileNumber(pileNumber);
        merged.setPlannedStartDate(request.getPlannedStartDate() != null ? request.getPlannedStartDate() : existing.getPlannedStartDate());
        merged.setPlannedEndDate(request.getPlannedEndDate() != null ? request.getPlannedEndDate() : existing.getPlannedEndDate());
        merged.setActualStartDate(request.getActualStartDate() != null ? request.getActualStartDate() : existing.getActualStartDate());
        merged.setActualEndDate(request.getActualEndDate() != null ? request.getActualEndDate() : existing.getActualEndDate());
        syncDerivedStatus(merged);
        merged.setDesignedPileTopElevation(request.getDesignedPileTopElevation() != null ? request.getDesignedPileTopElevation() : existing.getDesignedPileTopElevation());
        merged.setDesignedPileBottomElevation(request.getDesignedPileBottomElevation() != null ? request.getDesignedPileBottomElevation() : existing.getDesignedPileBottomElevation());
        merged.setDesignedPileLength(request.getDesignedPileLength() != null ? request.getDesignedPileLength() : existing.getDesignedPileLength());
        merged.setOverpourHeight(request.getOverpourHeight() != null ? request.getOverpourHeight() : existing.getOverpourHeight());
        merged.setDesignedVolume(request.getDesignedVolume() != null ? request.getDesignedVolume() : existing.getDesignedVolume());
        merged.setConcreteGrade(request.getConcreteGrade() != null ? request.getConcreteGrade() : existing.getConcreteGrade());
        merged.setOriginalGroundElevation(request.getOriginalGroundElevation() != null ? request.getOriginalGroundElevation() : existing.getOriginalGroundElevation());
        merged.setCasingTopElevation(request.getCasingTopElevation() != null ? request.getCasingTopElevation() : existing.getCasingTopElevation());
        merged.setHoleDepth(request.getHoleDepth() != null ? request.getHoleDepth() : existing.getHoleDepth());
        merged.setActualHoleDepth(request.getActualHoleDepth() != null ? request.getActualHoleDepth() : existing.getActualHoleDepth());
        merged.setReportedVolume(request.getReportedVolume() != null ? request.getReportedVolume() : existing.getReportedVolume());
        merged.setActualPouredVolume(request.getActualPouredVolume() != null ? request.getActualPouredVolume() : existing.getActualPouredVolume());
        merged.setActualPileTopElevation(request.getActualPileTopElevation() != null ? request.getActualPileTopElevation() : existing.getActualPileTopElevation());
        merged.setActualOverpourHeight(request.getActualOverpourHeight() != null ? request.getActualOverpourHeight() : existing.getActualOverpourHeight());
        merged.setPouringDate(request.getPouringDate() != null ? request.getPouringDate() : existing.getPouringDate());
        merged.setStartTime(request.getStartTime() != null ? request.getStartTime() : existing.getStartTime());
        merged.setEndTime(request.getEndTime() != null ? request.getEndTime() : existing.getEndTime());
        merged.setSpecialSituation(request.getSpecialSituation() != null ? request.getSpecialSituation() : existing.getSpecialSituation());
        merged.setDutyPerson(request.getDutyPerson() != null ? request.getDutyPerson() : existing.getDutyPerson());
        merged.setRemarks(request.getRemarks() != null ? request.getRemarks() : existing.getRemarks());
        return merged;
    }

    private PileConstructionLogRecord syncDerivedStatus(PileConstructionLogRecord record) {
        if (record == null) return null;
        record.setStatus(calculateStatus(record.getActualStartDate(), record.getActualEndDate()));
        return record;
    }

    private Integer normalizeId(Integer id) {
        if (id == null || id <= 0) throw DataModuleException.badRequest("DATA_PILE_ID_INVALID", "Invalid record ID", List.of("Record ID must be a positive integer"), "Check the id field in the request body");
        return id;
    }

    private String normalizePileNumber(String pileNumber) {
        if (pileNumber == null || pileNumber.isBlank()) {
            throw DataModuleException.badRequest(
                    "DATA_PILE_NUMBER_REQUIRED",
                    "Pile number cannot be blank",
                    List.of("Fill in pileNumber in the request body"),
                    "Example: {\"pileNumber\":\"Z445\"}"
            );
        }
        return pileNumber.trim();
    }

    private DataModuleException recordNotFound(Integer id) {
        return DataModuleException.notFound("DATA_PILE_NOT_FOUND", "Pile construction log record not found", List.of("Record ID: " + id), "Confirm the record exists and try again");
    }

    private DataModuleException recordNotFoundByPileNumber(String pileNumber) {
        return DataModuleException.notFound("DATA_PILE_NOT_FOUND", "Pile construction log record not found", List.of("Pile number: " + pileNumber), "Confirm the pile number exists and try again");
    }

    private String readRequiredString(Row row, int columnIndex, String fieldName) {
        String value = readOptionalString(row, columnIndex);
        if (!StringUtils.hasText(value)) throw new IllegalArgumentException(fieldName + " cannot be blank");
        return value.trim();
    }

    private String readOptionalString(Row row, Integer columnIndex) {
        if (columnIndex == null) return null;
        Cell cell = row == null ? null : row.getCell(columnIndex);
        if (cell == null) return null;
        String value = dataFormatter.formatCellValue(cell).trim();
        return value.isEmpty() ? null : value;
    }

    private BigDecimal readOptionalBigDecimal(Row row, Integer columnIndex) {
        if (columnIndex == null) return null;
        Cell cell = row == null ? null : row.getCell(columnIndex);
        if (cell == null || cell.getCellType() == CellType.BLANK) return null;
        if (cell.getCellType() == CellType.NUMERIC) return BigDecimal.valueOf(cell.getNumericCellValue());
        if (cell.getCellType() == CellType.FORMULA) {
            try { return BigDecimal.valueOf(cell.getNumericCellValue()); } catch (IllegalStateException ignored) {}
        }
        String value = dataFormatter.formatCellValue(cell).trim();
        if (value.isEmpty()) return null;
        try { return new BigDecimal(value); } catch (NumberFormatException ex) { return null; }
    }

    private LocalDate readRequiredDate(Row row, int columnIndex, String fieldName) {
        LocalDate value = readOptionalDate(row, columnIndex);
        if (value == null) throw new IllegalArgumentException(fieldName + " cannot be blank");
        return value;
    }

    private LocalDate readOptionalDate(Row row, Integer columnIndex) {
        if (columnIndex == null || row == null) return null;
        Cell cell = row.getCell(columnIndex);
        if (cell == null || cell.getCellType() == CellType.BLANK) return null;
        if (cell.getCellType() == CellType.NUMERIC) {
            if (DateUtil.isCellDateFormatted(cell)) return DateUtil.getLocalDateTime(cell.getNumericCellValue()).toLocalDate();
            double numericValue = cell.getNumericCellValue();
            if (numericValue > 20000) return DateUtil.getLocalDateTime(numericValue).toLocalDate();
        }
        String value = dataFormatter.formatCellValue(cell).trim();
        if (!StringUtils.hasText(value)) return null;
        String normalized = value.replace("/", "-").replace(".", "-");
        normalized = normalized.replace("\u5e74", "-").replace("\u6708", "-").replace("\u65e5", "");
        int blankIndex = normalized.indexOf(' ');
        if (blankIndex > 0) normalized = normalized.substring(0, blankIndex);
        int tIndex = normalized.indexOf('T');
        if (tIndex > 0) normalized = normalized.substring(0, tIndex);
        for (DateTimeFormatter formatter : DATE_FORMATTERS) {
            try { return LocalDate.parse(normalized, formatter); } catch (DateTimeParseException ignored) {}
        }
        throw new IllegalArgumentException("Unable to parse date: " + value);
    }

    private LocalTime readOptionalTime(Row row, Integer columnIndex) {
        if (columnIndex == null || row == null) return null;
        Cell cell = row.getCell(columnIndex);
        if (cell == null || cell.getCellType() == CellType.BLANK) return null;
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return DateUtil.getLocalDateTime(cell.getNumericCellValue()).toLocalTime().truncatedTo(ChronoUnit.SECONDS);
        }
        String value = dataFormatter.formatCellValue(cell).trim();
        if (value.isEmpty()) return null;
        try {
            if (value.length() == 5) return LocalTime.parse(value, DateTimeFormatter.ofPattern("HH:mm"));
            return LocalTime.parse(value);
        } catch (DateTimeParseException ex) { return null; }
    }

    private boolean isRowEmpty(Row row) {
        if (row == null) return true;
        short lastCellNum = row.getLastCellNum();
        if (lastCellNum < 0) return true;
        for (int i = 0; i < lastCellNum; i++) {
            Cell cell = row.getCell(i);
            if (cell != null && cell.getCellType() != CellType.BLANK) {
                String val = dataFormatter.formatCellValue(cell).trim();
                if (!val.isEmpty()) return false;
            }
        }
        return true;
    }

    private boolean isHeaderContinuationRow(Row row, HeaderIndexes indexes) {
        if (row == null || StringUtils.hasText(readOptionalString(row, indexes.pileNumberIndex()))) return false;
        int headerMatches = 0;
        if (matchesHeaderCell(row, indexes.pouringDateIndex(), "\u65e5\u671f", "\u6d47\u7b51\u65e5\u671f")) headerMatches++;
        if (matchesHeaderCell(row, indexes.startTimeIndex(), "\u5f00\u59cb\u65f6\u95f4")) headerMatches++;
        if (matchesHeaderCell(row, indexes.endTimeIndex(), "\u7ed3\u675f\u65f6\u95f4")) headerMatches++;
        return headerMatches >= 2;
    }

    private boolean matchesHeaderCell(Row row, Integer columnIndex, String... aliases) {
        if (row == null) return false;
        if (columnIndex != null) {
            String value = readOptionalString(row, columnIndex);
            if (matchesHeaderValue(value, aliases)) return true;
        }
        short lastCellNum = row.getLastCellNum();
        if (lastCellNum < 0) return false;
        for (int i = 0; i < lastCellNum; i++) {
            if (matchesHeaderValue(readOptionalString(row, i), aliases)) return true;
        }
        return false;
    }

    private boolean matchesHeaderValue(String value, String... aliases) {
        if (!StringUtils.hasText(value)) return false;
        String normalizedValue = normalizeHeader(value);
        for (String alias : aliases) if (normalizedValue.equals(normalizeHeader(alias))) return true;
        return false;
    }

    private String normalizeHeader(String header) {
        if (header == null) return "";
        return header.trim().replace("\u00A0", "").replace(" ", "").replace("_", "").replace("-", "")
                .replace(":", "").replace("\uff1a", "").replace("(", "").replace(")", "")
                .replace("\uff08", "").replace("\uff09", "").toLowerCase(Locale.ROOT);
    }

    private String safeFileName(String fileName) { return fileName == null || fileName.isBlank() ? "(unknown)" : fileName; }

    @Schema(description = "Pile log import result")
    public record ImportResult(int importedRows, int totalRows, int skippedRows, int failedRows, List<String> errors) {}

    private enum ImportTemplate { PILE_LOG, PROJECT_SCHEDULE }
    private record ParsedSheet(ImportTemplate template, List<PileConstructionLogRecord> records, int totalRows, int skippedRows, int failedRows, List<String> errors) {}
    private record HeaderIndexes(int pileNumberIndex, Integer designedPileTopElevationIndex, Integer designedPileBottomElevationIndex, Integer designedPileLengthIndex, Integer overpourHeightIndex, Integer designedVolumeIndex, Integer concreteGradeIndex, Integer originalGroundElevationIndex, Integer casingTopElevationIndex, Integer holeDepthIndex, Integer actualHoleDepthIndex, Integer reportedVolumeIndex, Integer actualPouredVolumeIndex, Integer actualPileTopElevationIndex, Integer actualOverpourHeightIndex, Integer pouringDateIndex, Integer startTimeIndex, Integer endTimeIndex, Integer specialSituationIndex, Integer dutyPersonIndex, Integer remarksIndex) {}
    private record ScheduleHeaderIndexes(int modelIdIndex, int plannedStartIndex, int plannedEndIndex, Integer actualStartIndex, Integer actualEndIndex) {}
}
