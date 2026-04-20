package com.qtz.airporteast2.data.controller;

import com.qtz.airporteast2.data.model.HubControlPointResultRecord;
import com.qtz.airporteast2.data.model.HubControlPointResultUpsertRequest;
import com.qtz.airporteast2.data.model.Result;
import com.qtz.airporteast2.data.service.HubControlPointResultService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/data/hub-control-point-results")
@ConditionalOnProperty(name = "data.module.enabled", havingValue = "true")
@Tag(name = "\u67a2\u7ebd\u63a7\u5236\u70b9\u6210\u679c", description = "\u67a2\u7ebd\u63a7\u5236\u70b9\u6210\u679c\u7684\u589e\u5220\u6539\u67e5\u63a5\u53e3")
public class HubControlPointResultController {

    private static final String MODULE_UNAVAILABLE_MESSAGE =
            "Data module datasource is not configured. Please complete datasource configuration first.";

    private final ObjectProvider<HubControlPointResultService> hubControlPointResultServiceProvider;

    public HubControlPointResultController(ObjectProvider<HubControlPointResultService> hubControlPointResultServiceProvider) {
        this.hubControlPointResultServiceProvider = hubControlPointResultServiceProvider;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "\u65b0\u589e\u67a2\u7ebd\u63a7\u5236\u70b9\u6210\u679c")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "\u65b0\u589e\u6210\u529f",
                    content = @Content(schema = @Schema(implementation = Result.class)))
    })
    public Result<HubControlPointResultRecord> create(@RequestBody HubControlPointResultUpsertRequest request) {
        return Result.ok(getHubControlPointResultService().create(request));
    }

    @GetMapping
    @Operation(summary = "\u67e5\u8be2\u5168\u90e8\u67a2\u7ebd\u63a7\u5236\u70b9\u6210\u679c")
    public Result<List<HubControlPointResultRecord>> findAll() {
        return Result.ok(getHubControlPointResultService().findAll());
    }

    @GetMapping("/{id}")
    @Operation(summary = "\u6309 ID \u67e5\u8be2\u67a2\u7ebd\u63a7\u5236\u70b9\u6210\u679c")
    public Result<HubControlPointResultRecord> findById(@PathVariable Integer id) {
        return Result.ok(getHubControlPointResultService().findById(id));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "\u6309 ID \u66f4\u65b0\u67a2\u7ebd\u63a7\u5236\u70b9\u6210\u679c")
    public Result<HubControlPointResultRecord> update(@PathVariable Integer id,
                                                      @RequestBody HubControlPointResultUpsertRequest request) {
        return Result.ok(getHubControlPointResultService().update(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "\u6309 ID \u5220\u9664\u67a2\u7ebd\u63a7\u5236\u70b9\u6210\u679c")
    public Result<Void> delete(@PathVariable Integer id) {
        getHubControlPointResultService().delete(id);
        return Result.ok();
    }

    private HubControlPointResultService getHubControlPointResultService() {
        HubControlPointResultService service = hubControlPointResultServiceProvider.getIfAvailable();
        if (service == null) {
            throw new IllegalStateException(MODULE_UNAVAILABLE_MESSAGE);
        }
        return service;
    }
}