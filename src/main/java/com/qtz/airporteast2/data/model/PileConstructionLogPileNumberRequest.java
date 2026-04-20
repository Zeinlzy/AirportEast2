package com.qtz.airporteast2.data.model;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Pile construction log pile number request")
public class PileConstructionLogPileNumberRequest {

    @Schema(description = "Pile number", example = "Z445", required = true)
    private String pileNumber;

    public String getPileNumber() {
        return pileNumber;
    }

    public void setPileNumber(String pileNumber) {
        this.pileNumber = pileNumber;
    }
}
