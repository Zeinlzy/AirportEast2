package com.qtz.airporteast2.alert.model;

public record AlertMeasurementPoint(
        String mpsId,
        String pointId,
        String name,
        String categoryName,
        Integer projectId,
        String projectName
) {
}
