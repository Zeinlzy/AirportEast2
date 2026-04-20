package com.qtz.airporteast2.data.model;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Update merged pile construction log by pile number request")
public class PileConstructionLogUpdateByPileNumberRequest extends PileConstructionLogWriteFields {

    @Schema(description = "Pile number", example = "Z445", required = true)
    private String pileNumber;

    public String getPileNumber() { return pileNumber; }
    public void setPileNumber(String pileNumber) { this.pileNumber = pileNumber; }
}
