package com.qtz.airporteast2.data.controller;

import com.qtz.airporteast2.data.model.PileConstructionLogRecord;
import com.qtz.airporteast2.data.service.PileConstructionLogService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PileConstructionLogControllerTest {

    @Test
    void findsRecordByIdFromJsonBody() throws Exception {
        PileConstructionLogService service = mock(PileConstructionLogService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<PileConstructionLogService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);
        when(service.findById(7)).thenReturn(buildRecord());

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new PileConstructionLogController(provider))
                .build();

        mockMvc.perform(
                        post("/api/data/pile-construction-log/query-by-id")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "id": 7
                                        }
                                        """)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(7))
                .andExpect(jsonPath("$.data.pileNumber").value("Z445"))
                .andExpect(jsonPath("$.data.actualStartDate").value("2026-03-03"))
                .andExpect(jsonPath("$.data.actualEndDate").value("2026-03-16"));

        verify(service).findById(7);
    }

    @Test
    void updatesRecordUsingIdFromJsonBody() throws Exception {
        PileConstructionLogService service = mock(PileConstructionLogService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<PileConstructionLogService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);
        when(service.update(any(PileConstructionLogRecord.class))).thenReturn(buildRecord());

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new PileConstructionLogController(provider))
                .build();

        mockMvc.perform(
                        put("/api/data/pile-construction-log")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "id": 7,
                                          "pileNumber": "Z445",
                                          "plannedStartDate": "2026-03-01"
                                        }
                                        """)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(7));

        verify(service).update(any(PileConstructionLogRecord.class));
    }

    @Test
    void updatesRecordUsingPileNumberFromJsonBody() throws Exception {
        PileConstructionLogService service = mock(PileConstructionLogService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<PileConstructionLogService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);
        when(service.updateByPileNumber(any(PileConstructionLogRecord.class))).thenReturn(buildRecord());

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new PileConstructionLogController(provider))
                .build();

        mockMvc.perform(
                        put("/api/data/pile-construction-log/by-pile-number")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "pileNumber": "Z445",
                                          "plannedStartDate": "2026-03-01"
                                        }
                                        """)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.pileNumber").value("Z445"));

        verify(service).updateByPileNumber(any(PileConstructionLogRecord.class));
    }

    @Test
    void deletesRecordUsingIdFromJsonBody() throws Exception {
        PileConstructionLogService service = mock(PileConstructionLogService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<PileConstructionLogService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new PileConstructionLogController(provider))
                .build();

        mockMvc.perform(
                        delete("/api/data/pile-construction-log")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "id": 7
                                        }
                                        """)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(service).delete(7);
    }

    @Test
    void deletesRecordUsingPileNumberFromJsonBody() throws Exception {
        PileConstructionLogService service = mock(PileConstructionLogService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<PileConstructionLogService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new PileConstructionLogController(provider))
                .build();

        mockMvc.perform(
                        delete("/api/data/pile-construction-log/by-pile-number")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "pileNumber": "Z445"
                                        }
                                        """)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(service).deleteByPileNumber("Z445");
    }

    private PileConstructionLogRecord buildRecord() {
        PileConstructionLogRecord record = new PileConstructionLogRecord();
        record.setId(7);
        record.setPileNumber("Z445");
        record.setPlannedStartDate(LocalDate.of(2026, 3, 1));
        record.setActualStartDate(LocalDate.of(2026, 3, 3));
        record.setActualEndDate(LocalDate.of(2026, 3, 16));
        return record;
    }
}
