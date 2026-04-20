package com.qtz.airporteast2.data.model;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Pile construction log ID request")
public class PileConstructionLogIdRequest {

    @Schema(description = "Record ID", example = "1", required = true)
    private Integer id;

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }
}
