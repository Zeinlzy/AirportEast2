package com.qtz.airporteast2.data.model;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Create merged pile construction log request")
public class PileConstructionLogCreateRequest extends PileConstructionLogWriteFields {

    @Schema(description = "Pile number", example = "Z445", required = true)
    private String pileNumber;

    public String getPileNumber() {
        return pileNumber;
    }

    public void setPileNumber(String pileNumber) {
        this.pileNumber = pileNumber;
    }
}
