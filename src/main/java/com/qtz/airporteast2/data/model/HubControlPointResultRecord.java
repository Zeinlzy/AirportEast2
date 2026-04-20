package com.qtz.airporteast2.data.model;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

@Schema(description = "Hub control point result record")
public class HubControlPointResultRecord {

    @Schema(description = "Record ID", example = "1")
    private Integer id;

    @Schema(description = "Point code", example = "SDCPI01", required = true)
    private String pointCode;

    @Schema(description = "Coordinate X (m)", example = "2504200.2586")
    private BigDecimal coordinateX;

    @Schema(description = "Coordinate Y (m)", example = "481734.0654")
    private BigDecimal coordinateY;

    @Schema(description = "Elevation (m)", example = "15.6255")
    private BigDecimal elevation;

    @Schema(description = "Remark", example = "2025年12月交桩复测成果")
    private String remark;

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getPointCode() {
        return pointCode;
    }

    public void setPointCode(String pointCode) {
        this.pointCode = pointCode;
    }

    public BigDecimal getCoordinateX() {
        return coordinateX;
    }

    public void setCoordinateX(BigDecimal coordinateX) {
        this.coordinateX = coordinateX;
    }

    public BigDecimal getCoordinateY() {
        return coordinateY;
    }

    public void setCoordinateY(BigDecimal coordinateY) {
        this.coordinateY = coordinateY;
    }

    public BigDecimal getElevation() {
        return elevation;
    }

    public void setElevation(BigDecimal elevation) {
        this.elevation = elevation;
    }

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }
}
