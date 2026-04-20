package com.qtz.airporteast2.data.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.data.service.ControlPointsConfigService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ControlPointsConfigControllerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void returnsStoredConfig() throws Exception {
        ControlPointsConfigService service = mock(ControlPointsConfigService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<ControlPointsConfigService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);

        JsonNode config = objectMapper.readTree("""
                {"title":"控制点","children":[{"ref":"poi"}]}
                """);
        when(service.findCurrentConfig()).thenReturn(config);

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new ControlPointsConfigController(provider))
                .build();

        mockMvc.perform(get("/api/data/control-points-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.title").value("控制点"))
                .andExpect(jsonPath("$.data.children[0].ref").value("poi"));
    }

    @Test
    void replacesStoredConfig() throws Exception {
        ControlPointsConfigService service = mock(ControlPointsConfigService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<ControlPointsConfigService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(service);

        JsonNode config = objectMapper.readTree("""
                {"title":"控制点","children":[]}
                """);
        when(service.replaceCurrentConfig(any(JsonNode.class))).thenReturn(config);

        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new ControlPointsConfigController(provider))
                .build();

        mockMvc.perform(
                        put("/api/data/control-points-config")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {
                                          "title": "控制点",
                                          "children": []
                                        }
                                        """)
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.title").value("控制点"))
                .andExpect(jsonPath("$.data.children").isArray());

        verify(service).replaceCurrentConfig(any(JsonNode.class));
    }
}
