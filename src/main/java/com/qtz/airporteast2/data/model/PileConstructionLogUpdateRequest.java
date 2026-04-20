package com.qtz.airporteast2.data.model;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Update merged pile construction log by id request")
public class PileConstructionLogUpdateRequest extends PileConstructionLogWriteFields {

    @Schema(description = "Record ID", example = "1", required = true)
    private Integer id;

    @Schema(description = "Pile number", example = "Z445")
    private String pileNumber;

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getPileNumber() {
        return pileNumber;
    }

    public void setPileNumber(String pileNumber) {
        this.pileNumber = pileNumber;
    }
}
