package com.qtz.airporteast2.data.controller;

import com.qtz.airporteast2.data.model.PileConstructionLogRecord;
import com.qtz.airporteast2.data.service.PileConstructionLogService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProjectScheduleCompatibilityControllerTest {

    @Test
    void returnsCompletedRecordsUsingLegacyFieldNames() throws Exception {
        PileConstructionLogService service = mock(PileConstructionLogService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<PileConstructionLogService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);
        when(service.findAll()).thenReturn(List.of(buildCompletedRecord()));

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new ProjectScheduleCompatibilityController(provider))
                .build();

        mockMvc.perform(get("/api/data/project-schedule/completed"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data[0].modelId").value("Z445"))
                .andExpect(jsonPath("$.data[0].actualStartDate").value("2026-03-03"))
                .andExpect(jsonPath("$.data[0].actualEndDate").value("2026-03-16"))
                .andExpect(jsonPath("$.data[0].status").value("已完成"));
    }

    @Test
    void updatesActualDatesUsingLegacyModelIdPayload() throws Exception {
        PileConstructionLogService service = mock(PileConstructionLogService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<PileConstructionLogService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);
        when(service.updateByPileNumber(any(PileConstructionLogRecord.class))).thenReturn(buildInProgressRecord());

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new ProjectScheduleCompatibilityController(provider))
                .build();

        mockMvc.perform(
                        post("/api/data/project-schedule/actual-dates")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "modelId": "Z445",
                                          "actualStartDate": "2026-03-03"
                                        }
                                        """)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.modelId").value("Z445"))
                .andExpect(jsonPath("$.data.actualStartDate").value("2026-03-03"))
                .andExpect(jsonPath("$.data.status").value("施工中"));

        ArgumentCaptor<PileConstructionLogRecord> captor = ArgumentCaptor.forClass(PileConstructionLogRecord.class);
        verify(service).updateByPileNumber(captor.capture());
        PileConstructionLogRecord request = captor.getValue();
        org.junit.jupiter.api.Assertions.assertEquals("Z445", request.getPileNumber());
        org.junit.jupiter.api.Assertions.assertEquals(LocalDate.of(2026, 3, 3), request.getActualStartDate());
    }

    @Test
    void delegatesLegacyImportEndpointToPileImport() throws Exception {
        PileConstructionLogService service = mock(PileConstructionLogService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<PileConstructionLogService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);
        when(service.importExcel(any())).thenReturn(new PileConstructionLogService.ImportResult(1, 1, 0, 0, List.of()));

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new ProjectScheduleCompatibilityController(provider))
                .build();

        mockMvc.perform(
                        multipart("/api/data/project-schedule/import")
                                .file("file", "demo".getBytes())
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.importedRows").value(1));
    }

    private PileConstructionLogRecord buildCompletedRecord() {
        PileConstructionLogRecord record = new PileConstructionLogRecord();
        record.setPileNumber("Z445");
        record.setPlannedStartDate(LocalDate.of(2026, 3, 1));
        record.setPlannedEndDate(LocalDate.of(2026, 3, 15));
        record.setActualStartDate(LocalDate.of(2026, 3, 3));
        record.setActualEndDate(LocalDate.of(2026, 3, 16));
        record.setStatus("已完成");
        return record;
    }

    private PileConstructionLogRecord buildInProgressRecord() {
        PileConstructionLogRecord record = new PileConstructionLogRecord();
        record.setPileNumber("Z445");
        record.setActualStartDate(LocalDate.of(2026, 3, 3));
        record.setStatus("施工中");
        return record;
    }
}
