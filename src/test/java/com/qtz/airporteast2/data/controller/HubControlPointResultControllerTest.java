package com.qtz.airporteast2.data.controller;

import com.qtz.airporteast2.data.model.HubControlPointResultRecord;
import com.qtz.airporteast2.data.service.HubControlPointResultService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HubControlPointResultControllerTest {

    @Test
    void createsRecord() throws Exception {
        HubControlPointResultService service = mock(HubControlPointResultService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<HubControlPointResultService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);

        HubControlPointResultRecord record = buildRecord();
        when(service.create(org.mockito.ArgumentMatchers.any())).thenReturn(record);

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new HubControlPointResultController(provider))
                .build();

        mockMvc.perform(
                        post("/api/data/hub-control-point-results")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "pointCode": "SDCPI01",
                                          "coordinateX": 2504200.2586,
                                          "coordinateY": 481734.0654,
                                          "remark": "交桩成果"
                                        }
                                        """)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(1))
                .andExpect(jsonPath("$.data.pointCode").value("SDCPI01"))
                .andExpect(jsonPath("$.data.remark").value("交桩成果"));
    }

    @Test
    void listsRecords() throws Exception {
        HubControlPointResultService service = mock(HubControlPointResultService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<HubControlPointResultService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);
        when(service.findAll()).thenReturn(List.of(buildRecord()));

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new HubControlPointResultController(provider))
                .build();

        mockMvc.perform(get("/api/data/hub-control-point-results"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data[0].pointCode").value("SDCPI01"));
    }

    @Test
    void deletesRecordById() throws Exception {
        HubControlPointResultService service = mock(HubControlPointResultService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<HubControlPointResultService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new HubControlPointResultController(provider))
                .build();

        mockMvc.perform(delete("/api/data/hub-control-point-results/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(service).delete(5);
    }

    private HubControlPointResultRecord buildRecord() {
        HubControlPointResultRecord record = new HubControlPointResultRecord();
        record.setId(1);
        record.setPointCode("SDCPI01");
        record.setCoordinateX(new BigDecimal("2504200.2586"));
        record.setCoordinateY(new BigDecimal("481734.0654"));
        record.setElevation(null);
        record.setRemark("交桩成果");
        return record;
    }
}
