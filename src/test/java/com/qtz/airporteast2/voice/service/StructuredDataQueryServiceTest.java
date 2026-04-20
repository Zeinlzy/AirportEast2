package com.qtz.airporteast2.voice.service;

import com.qtz.airporteast2.data.exception.DataModuleException;
import com.qtz.airporteast2.data.model.HubControlPointResultRecord;
import com.qtz.airporteast2.data.model.PileConstructionLogRecord;
import com.qtz.airporteast2.data.service.HubControlPointResultService;
import com.qtz.airporteast2.data.service.PileConstructionLogService;
import com.qtz.airporteast2.voice.service.model.StructuredQueryContext;
import com.qtz.airporteast2.voice.service.model.StructuredQueryResult;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StructuredDataQueryServiceTest {

    @Test
    void matchesPileStatusByExactCode() {
        PileConstructionLogService pileService = mock(PileConstructionLogService.class);
        when(pileService.findByPileNumber("Z445")).thenReturn(pile("Z445", "已完成", "张三"));
        StructuredDataQueryService service = new StructuredDataQueryService(pileService, null, null);

        StructuredQueryResult result = service.query("Z445 状态怎么样", null);

        assertEquals(StructuredQueryResult.Status.HIT, result.status());
        assertEquals("pile", result.dataType());
        assertEquals(List.of("Z445"), result.identifiers());
        assertTrue(result.answer().contains("已完成"));
        assertNotNull(result.nextContext());
    }

    @Test
    void normalizesSpokenPileCodeForPouringQuery() {
        PileConstructionLogService pileService = mock(PileConstructionLogService.class);
        PileConstructionLogRecord record = pile("Z445", "已完成", "张三");
        record.setPouringDate(LocalDate.of(2026, 3, 7));
        record.setStartTime(LocalTime.of(14, 42));
        record.setEndTime(LocalTime.of(15, 5));
        when(pileService.findByPileNumber("Z445")).thenReturn(record);
        StructuredDataQueryService service = new StructuredDataQueryService(pileService, null, null);

        StructuredQueryResult result = service.query("桩四四五浇筑时间", null);

        assertEquals(StructuredQueryResult.Status.HIT, result.status());
        assertTrue(result.answer().contains("浇筑日期：2026-03-07"));
        assertTrue(result.answer().contains("开始时间：14:42"));
    }

    @Test
    void matchesPileStatusByAnyLetterPrefix() {
        PileConstructionLogService pileService = mock(PileConstructionLogService.class);
        when(pileService.findByPileNumber("H445")).thenReturn(pile("H445", "已完成", "张三"));
        StructuredDataQueryService service = new StructuredDataQueryService(pileService, null, null);

        StructuredQueryResult result = service.query("H445 状态怎么样", null);

        assertEquals(StructuredQueryResult.Status.HIT, result.status());
        assertEquals("pile", result.dataType());
        assertEquals(List.of("H445"), result.identifiers());
        assertTrue(result.answer().contains("已完成"));
    }

    @Test
    void returnsMultiplePileRecordsAndMissingItems() {
        PileConstructionLogService pileService = mock(PileConstructionLogService.class);
        when(pileService.findByPileNumber("Z445")).thenReturn(pile("Z445", "已完成", "张三"));
        when(pileService.findByPileNumber("Z453")).thenThrow(notFound("Z453"));
        StructuredDataQueryService service = new StructuredDataQueryService(pileService, null, null);

        StructuredQueryResult result = service.query("Z445和Z453的进度", null);

        assertEquals(StructuredQueryResult.Status.HIT, result.status());
        assertTrue(result.answer().contains("Z445"));
        assertTrue(result.answer().contains("未查到：Z453"), result.answer());
    }

    @Test
    void aggregatesStatusAndDutyTop() {
        PileConstructionLogService pileService = mock(PileConstructionLogService.class);
        when(pileService.findAll()).thenReturn(List.of(
                pile("Z1", "已完成", "张三"),
                pile("Z2", "已完成", "张三"),
                pile("Z3", "施工中", "李四")
        ));
        StructuredDataQueryService service = new StructuredDataQueryService(pileService, null, null);

        StructuredQueryResult status = service.query("已完成多少根桩", null);
        StructuredQueryResult duty = service.query("谁值班最多", null);

        assertEquals(StructuredQueryResult.Status.HIT, status.status());
        assertTrue(status.answer().contains("已完成桩基 2 根"));
        assertEquals(StructuredQueryResult.Status.HIT, duty.status());
        assertTrue(duty.answer().contains("张三 2 根"));
    }

    @Test
    void normalizesPointCodeAndFallsBackToLeadingZeroLookup() {
        HubControlPointResultService pointService = mock(HubControlPointResultService.class);
        when(pointService.findByPointCode("SDCPI1")).thenThrow(notFound("SDCPI1"));
        when(pointService.findByPointCode("SDCPI01")).thenReturn(point("SDCPI01"));
        StructuredDataQueryService service = new StructuredDataQueryService(null, pointService, null);

        StructuredQueryResult result = service.query("SDCPI 一 的坐标", null);

        assertEquals(StructuredQueryResult.Status.HIT, result.status());
        assertEquals("point", result.dataType());
        assertTrue(result.answer().contains("X：2505575.3058"));
        assertTrue(result.answer().contains("Y：481734.0654"));
    }

    @Test
    void returnsPointCoordinateAndElevationWhenBothAreRequested() {
        HubControlPointResultService pointService = mock(HubControlPointResultService.class);
        when(pointService.findByPointCode("SDCPI07")).thenReturn(point("SDCPI07"));
        StructuredDataQueryService service = new StructuredDataQueryService(null, pointService, null);

        StructuredQueryResult result = service.query("SDCPI07 的坐标和高程", null);

        assertEquals(StructuredQueryResult.Status.HIT, result.status());
        assertTrue(result.answer().contains("X：2505575.3058"));
        assertTrue(result.answer().contains("Y：481734.0654"));
        assertTrue(result.answer().contains("高程：15.6255"));
    }

    @Test
    void keepsSingleLetterPointPrefixAsPointQuery() {
        HubControlPointResultService pointService = mock(HubControlPointResultService.class);
        when(pointService.findByPointCode("D1")).thenReturn(point("D1"));
        StructuredDataQueryService service = new StructuredDataQueryService(null, pointService, null);

        StructuredQueryResult result = service.query("D1 的坐标", null);

        assertEquals(StructuredQueryResult.Status.HIT, result.status());
        assertEquals("point", result.dataType());
        assertEquals(List.of("D1"), result.identifiers());
        assertTrue(result.answer().contains("X：2505575.3058"));
    }

    @Test
    void returnsNotFoundForExplicitUnknownPile() {
        PileConstructionLogService pileService = mock(PileConstructionLogService.class);
        when(pileService.findByPileNumber("Z99999")).thenThrow(notFound("Z99999"));
        StructuredDataQueryService service = new StructuredDataQueryService(pileService, null, null);

        StructuredQueryResult result = service.query("Z99999 状态", null);

        assertEquals(StructuredQueryResult.Status.NOT_FOUND, result.status());
        assertTrue(result.answer().contains("未查到桩号 Z99999"));
    }

    @Test
    void reusesPreviousPileContextForShortFollowUp() {
        PileConstructionLogService pileService = mock(PileConstructionLogService.class);
        PileConstructionLogRecord record = pile("Z453", "已完成", "李四");
        record.setActualPouredVolume(new BigDecimal("9.5"));
        when(pileService.findByPileNumber("Z453")).thenReturn(record);
        StructuredDataQueryService service = new StructuredDataQueryService(pileService, null, null);

        StructuredQueryContext context = new StructuredQueryContext("pile", List.of("Z453"), "status", System.currentTimeMillis());
        StructuredQueryResult result = service.query("浇筑方量呢", context);

        assertEquals(StructuredQueryResult.Status.HIT, result.status());
        assertTrue(result.answer().contains("实际浇筑方量：9.5"));
    }

    @Test
    void returnsFallbackWhenDataServiceFails() {
        PileConstructionLogService pileService = mock(PileConstructionLogService.class);
        when(pileService.findAll()).thenThrow(new IllegalStateException("db down"));
        StructuredDataQueryService service = new StructuredDataQueryService(pileService, null, null);

        StructuredQueryResult result = service.query("已完成多少根桩", null);

        assertEquals(StructuredQueryResult.Status.FALLBACK, result.status());
    }

    private PileConstructionLogRecord pile(String pileNumber, String status, String dutyPerson) {
        PileConstructionLogRecord record = new PileConstructionLogRecord();
        record.setPileNumber(pileNumber);
        record.setStatus(status);
        record.setDutyPerson(dutyPerson);
        record.setPlannedStartDate(LocalDate.of(2026, 3, 1));
        record.setPlannedEndDate(LocalDate.of(2026, 3, 10));
        return record;
    }

    private HubControlPointResultRecord point(String pointCode) {
        HubControlPointResultRecord record = new HubControlPointResultRecord();
        record.setPointCode(pointCode);
        record.setCoordinateX(new BigDecimal("2505575.3058"));
        record.setCoordinateY(new BigDecimal("481734.0654"));
        record.setElevation(new BigDecimal("15.6255"));
        return record;
    }

    private DataModuleException notFound(String code) {
        return DataModuleException.notFound("NOT_FOUND", "not found", List.of(code), "");
    }
}
