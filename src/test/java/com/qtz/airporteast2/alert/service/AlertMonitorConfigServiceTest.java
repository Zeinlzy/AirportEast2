package com.qtz.airporteast2.alert.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.alert.mapper.AlertMonitorConfigMapper;
import com.qtz.airporteast2.alert.model.AlertMonitorConfigRecord;
import com.qtz.airporteast2.alert.model.AlertMonitorConfigRequest;
import com.qtz.airporteast2.alert.model.AlertMonitorConfigView;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AlertMonitorConfigServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void replaceCurrentConfigPersistsFixedProjectId() {
        AlertMonitorConfigMapper mapper = mock(AlertMonitorConfigMapper.class);
        AlertMonitorConfigService service = new AlertMonitorConfigService(mapper, objectMapper);

        when(mapper.findLatest()).thenReturn(null);
        doAnswer(invocation -> {
            AlertMonitorConfigRecord record = invocation.getArgument(0);
            record.setId(1L);
            return 1;
        }).when(mapper).insert(any(AlertMonitorConfigRecord.class));

        AlertMonitorConfigRequest request = new AlertMonitorConfigRequest();
        request.setEnabled(true);
        request.setProjectId(1);
        request.setProjectName("custom");
        request.setRecipients(java.util.List.of("13800138000"));

        AlertMonitorConfigView saved = service.replaceCurrentConfig(request);
        ArgumentCaptor<AlertMonitorConfigRecord> captor = ArgumentCaptor.forClass(AlertMonitorConfigRecord.class);

        verify(mapper).insert(captor.capture());
        assertEquals(AlertMonitorConfigService.FIXED_PROJECT_ID, captor.getValue().getProjectId());
        assertEquals(AlertMonitorConfigService.FIXED_PROJECT_ID, saved.getProjectId());
    }

    @Test
    void findCurrentConfigReturnsFixedProjectId() {
        AlertMonitorConfigMapper mapper = mock(AlertMonitorConfigMapper.class);
        AlertMonitorConfigService service = new AlertMonitorConfigService(mapper, objectMapper);

        AlertMonitorConfigRecord record = new AlertMonitorConfigRecord();
        record.setId(8L);
        record.setEnabled(true);
        record.setProjectId(1);
        record.setProjectName("stored");
        record.setRecipientsJson("[\"13800138000\"]");
        when(mapper.findLatest()).thenReturn(record);

        AlertMonitorConfigView view = service.findCurrentConfig();

        assertEquals(AlertMonitorConfigService.FIXED_PROJECT_ID, view.getProjectId());
        assertEquals(java.util.List.of("13800138000"), view.getRecipients());
    }
}
