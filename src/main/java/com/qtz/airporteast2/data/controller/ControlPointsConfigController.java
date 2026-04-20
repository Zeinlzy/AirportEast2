package com.qtz.airporteast2.data.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.qtz.airporteast2.data.model.Result;
import com.qtz.airporteast2.data.service.ControlPointsConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/data/control-points-config")
@ConditionalOnProperty(name = "data.module.enabled", havingValue = "true")
@Tag(name = "\u63a7\u5236\u70b9\u914d\u7f6e", description = "\u67e5\u8be2\u6216\u6574\u4f53\u66ff\u6362\u63a7\u5236\u70b9 JSON \u914d\u7f6e")
public class ControlPointsConfigController {

    private static final String MODULE_UNAVAILABLE_MESSAGE =
            "Data module datasource is not configured. Please complete datasource configuration first.";

    private final ObjectProvider<ControlPointsConfigService> controlPointsConfigServiceProvider;

    public ControlPointsConfigController(ObjectProvider<ControlPointsConfigService> controlPointsConfigServiceProvider) {
        this.controlPointsConfigServiceProvider = controlPointsConfigServiceProvider;
    }

    @GetMapping
    @Operation(summary = "\u67e5\u8be2\u5f53\u524d\u63a7\u5236\u70b9\u914d\u7f6e", description = "\u8fd4\u56de\u5f53\u524d\u4fdd\u5b58\u7684\u5b8c\u6574\u63a7\u5236\u70b9 JSON \u914d\u7f6e")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "\u67e5\u8be2\u6210\u529f",
                    content = @Content(schema = @Schema(implementation = Result.class)))
    })
    public Result<JsonNode> findCurrentConfig() {
        return Result.ok(getControlPointsConfigService().findCurrentConfig());
    }

    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "\u66ff\u6362\u63a7\u5236\u70b9\u914d\u7f6e", description = "\u4f7f\u7528\u8bf7\u6c42\u4f53\u4e2d\u7684\u5b8c\u6574 JSON \u8986\u76d6\u5f53\u524d\u914d\u7f6e")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "\u66f4\u65b0\u6210\u529f",
                    content = @Content(schema = @Schema(implementation = Result.class)))
    })
    public Result<JsonNode> replaceCurrentConfig(@RequestBody JsonNode requestBody) {
        return Result.ok(getControlPointsConfigService().replaceCurrentConfig(requestBody));
    }

    private ControlPointsConfigService getControlPointsConfigService() {
        ControlPointsConfigService service = controlPointsConfigServiceProvider.getIfAvailable();
        if (service == null) {
            throw new IllegalStateException(MODULE_UNAVAILABLE_MESSAGE);
        }
        return service;
    }
}