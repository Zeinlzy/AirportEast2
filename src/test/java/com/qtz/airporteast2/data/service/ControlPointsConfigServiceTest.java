package com.qtz.airporteast2.data.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.data.exception.DataModuleException;
import com.qtz.airporteast2.data.mapper.ControlPointsConfigMapper;
import com.qtz.airporteast2.data.model.ControlPointsConfigRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ControlPointsConfigServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void returnsNullWhenNoConfigExists() {
        ControlPointsConfigMapper mapper = mock(ControlPointsConfigMapper.class);
        ControlPointsConfigService service = new ControlPointsConfigService(mapper, objectMapper);

        when(mapper.findLatest()).thenReturn(null);

        assertNull(service.findCurrentConfig());
    }

    @Test
    void returnsParsedConfigWhenStoredRecordExists() throws Exception {
        ControlPointsConfigMapper mapper = mock(ControlPointsConfigMapper.class);
        ControlPointsConfigService service = new ControlPointsConfigService(mapper, objectMapper);

        ControlPointsConfigRecord record = new ControlPointsConfigRecord();
        record.setId(1L);
        record.setDataJson("""
                {"title":"控制点","children":[]}
                """);
        when(mapper.findLatest()).thenReturn(record);

        JsonNode result = service.findCurrentConfig();

        assertEquals("控制点", result.get("title").asText());
        assertEquals(0, result.get("children").size());
    }

    @Test
    void insertsConfigWhenNoStoredRecordExists() throws Exception {
        ControlPointsConfigMapper mapper = mock(ControlPointsConfigMapper.class);
        ControlPointsConfigService service = new ControlPointsConfigService(mapper, objectMapper);

        when(mapper.findLatest()).thenReturn(null);
        doAnswer(invocation -> {
            ControlPointsConfigRecord record = invocation.getArgument(0);
            record.setId(1L);
            return 1;
        }).when(mapper).insert(any(ControlPointsConfigRecord.class));

        JsonNode request = objectMapper.readTree("""
                {"title":"控制点","children":[{"ref":"poi"}]}
                """);

        JsonNode saved = service.replaceCurrentConfig(request);

        ArgumentCaptor<ControlPointsConfigRecord> captor = ArgumentCaptor.forClass(ControlPointsConfigRecord.class);
        verify(mapper).insert(captor.capture());
        assertEquals("控制点", saved.get("title").asText());
        assertEquals("{\"title\":\"控制点\",\"children\":[{\"ref\":\"poi\"}]}", captor.getValue().getDataJson());
    }

    @Test
    void updatesExistingConfigWhenRecordAlreadyExists() throws Exception {
        ControlPointsConfigMapper mapper = mock(ControlPointsConfigMapper.class);
        ControlPointsConfigService service = new ControlPointsConfigService(mapper, objectMapper);

        ControlPointsConfigRecord record = new ControlPointsConfigRecord();
        record.setId(8L);
        record.setDataJson("{\"title\":\"旧配置\"}");
        when(mapper.findLatest()).thenReturn(record);
        when(mapper.updateById(8L, "{\"title\":\"新配置\",\"children\":[]}")).thenReturn(1);

        JsonNode request = objectMapper.readTree("""
                {"title":"新配置","children":[]}
                """);

        JsonNode saved = service.replaceCurrentConfig(request);

        verify(mapper).updateById(8L, "{\"title\":\"新配置\",\"children\":[]}");
        verify(mapper, never()).insert(any(ControlPointsConfigRecord.class));
        assertEquals("新配置", saved.get("title").asText());
    }

    @Test
    void rejectsNullConfigBody() {
        ControlPointsConfigMapper mapper = mock(ControlPointsConfigMapper.class);
        ControlPointsConfigService service = new ControlPointsConfigService(mapper, objectMapper);

        DataModuleException exception = assertThrows(DataModuleException.class, () -> service.replaceCurrentConfig(null));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("控制点配置不能为空", exception.getMessage());
    }
}
