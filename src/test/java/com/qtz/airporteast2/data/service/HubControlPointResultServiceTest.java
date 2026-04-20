package com.qtz.airporteast2.data.service;

import com.qtz.airporteast2.data.exception.DataModuleException;
import com.qtz.airporteast2.data.mapper.HubControlPointResultMapper;
import com.qtz.airporteast2.data.model.HubControlPointResultRecord;
import com.qtz.airporteast2.data.model.HubControlPointResultUpsertRequest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HubControlPointResultServiceTest {

    @Test
    void createsRecordWhenPointCodeIsAvailable() {
        HubControlPointResultMapper mapper = mock(HubControlPointResultMapper.class);
        HubControlPointResultService service = new HubControlPointResultService(mapper);

        when(mapper.findByPointCode("SDCPI01")).thenReturn(null);
        doAnswer(invocation -> {
            HubControlPointResultRecord record = invocation.getArgument(0);
            record.setId(11);
            return 1;
        }).when(mapper).insert(any(HubControlPointResultRecord.class));

        HubControlPointResultRecord saved = service.create(buildRequest("SDCPI01"));

        assertNotNull(saved);
        assertEquals(11, saved.getId());
        assertEquals("SDCPI01", saved.getPointCode());
        assertEquals("交桩成果", saved.getRemark());
    }

    @Test
    void rejectsDuplicatePointCodeOnCreate() {
        HubControlPointResultMapper mapper = mock(HubControlPointResultMapper.class);
        HubControlPointResultService service = new HubControlPointResultService(mapper);

        HubControlPointResultRecord existing = new HubControlPointResultRecord();
        existing.setId(3);
        existing.setPointCode("SDCPI01");
        when(mapper.findByPointCode("SDCPI01")).thenReturn(existing);

        DataModuleException exception = assertThrows(
                DataModuleException.class,
                () -> service.create(buildRequest("SDCPI01"))
        );

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("点号已存在，无法重复保存", exception.getMessage());
        verify(mapper, never()).insert(any(HubControlPointResultRecord.class));
    }

    @Test
    void updatesRecordById() {
        HubControlPointResultMapper mapper = mock(HubControlPointResultMapper.class);
        HubControlPointResultService service = new HubControlPointResultService(mapper);

        HubControlPointResultRecord existing = new HubControlPointResultRecord();
        existing.setId(9);
        existing.setPointCode("OLD-01");
        when(mapper.findById(9)).thenReturn(existing);
        when(mapper.findByPointCode("D1")).thenReturn(null);
        when(mapper.updateById(any(HubControlPointResultRecord.class))).thenReturn(1);

        HubControlPointResultUpsertRequest request = buildRequest("D1");
        request.setRemark("加密成果");
        HubControlPointResultRecord updated = service.update(9, request);

        ArgumentCaptor<HubControlPointResultRecord> captor = ArgumentCaptor.forClass(HubControlPointResultRecord.class);
        verify(mapper).updateById(captor.capture());

        assertEquals(9, updated.getId());
        assertEquals("D1", updated.getPointCode());
        assertEquals("加密成果", updated.getRemark());
        assertEquals("D1", captor.getValue().getPointCode());
    }

    @Test
    void rejectsIncompleteCoordinates() {
        HubControlPointResultMapper mapper = mock(HubControlPointResultMapper.class);
        HubControlPointResultService service = new HubControlPointResultService(mapper);

        HubControlPointResultUpsertRequest request = buildRequest("SDBM04");
        request.setCoordinateY(null);

        DataModuleException exception = assertThrows(DataModuleException.class, () -> service.create(request));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals("坐标X和坐标Y需要同时填写或同时为空", exception.getMessage());
    }

    @Test
    void deletesExistingRecord() {
        HubControlPointResultMapper mapper = mock(HubControlPointResultMapper.class);
        HubControlPointResultService service = new HubControlPointResultService(mapper);

        HubControlPointResultRecord existing = new HubControlPointResultRecord();
        existing.setId(7);
        when(mapper.findById(7)).thenReturn(existing);
        when(mapper.deleteById(7)).thenReturn(1);

        service.delete(7);

        verify(mapper).deleteById(7);
    }

    @Test
    void returnsAllRecords() {
        HubControlPointResultMapper mapper = mock(HubControlPointResultMapper.class);
        HubControlPointResultService service = new HubControlPointResultService(mapper);

        when(mapper.findAll()).thenReturn(List.of(new HubControlPointResultRecord()));

        assertEquals(1, service.findAll().size());
    }

    @Test
    void allowsNullRemark() {
        HubControlPointResultMapper mapper = mock(HubControlPointResultMapper.class);
        HubControlPointResultService service = new HubControlPointResultService(mapper);

        when(mapper.findByPointCode("SDBM04")).thenReturn(null);
        doAnswer(invocation -> {
            HubControlPointResultRecord record = invocation.getArgument(0);
            record.setId(12);
            return 1;
        }).when(mapper).insert(any(HubControlPointResultRecord.class));

        HubControlPointResultUpsertRequest request = buildRequest("SDBM04");
        request.setRemark(null);

        HubControlPointResultRecord saved = service.create(request);

        assertEquals(12, saved.getId());
        assertEquals("SDBM04", saved.getPointCode());
        assertNull(saved.getRemark());
    }

    private HubControlPointResultUpsertRequest buildRequest(String pointCode) {
        HubControlPointResultUpsertRequest request = new HubControlPointResultUpsertRequest();
        request.setPointCode(pointCode);
        request.setCoordinateX(new BigDecimal("2504200.2586"));
        request.setCoordinateY(new BigDecimal("481734.0654"));
        request.setElevation(null);
        request.setRemark("交桩成果");
        return request;
    }
}
