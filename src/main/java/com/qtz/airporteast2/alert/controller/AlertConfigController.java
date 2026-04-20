package com.qtz.airporteast2.alert.controller;

import com.qtz.airporteast2.alert.model.AlertMonitorConfigRequest;
import com.qtz.airporteast2.alert.model.AlertMonitorConfigView;
import com.qtz.airporteast2.alert.service.AlertMonitorConfigService;
import com.qtz.airporteast2.data.model.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/alert/config")
@ConditionalOnProperty(name = "alert.module.enabled", havingValue = "true")
@Tag(name = "Alert 配置", description = "读取和维护 Alert 模块监测配置")
public class AlertConfigController {

    private final AlertMonitorConfigService alertMonitorConfigService;

    public AlertConfigController(AlertMonitorConfigService alertMonitorConfigService) {
        this.alertMonitorConfigService = alertMonitorConfigService;
    }

    @GetMapping
    @Operation(summary = "读取当前 Alert 配置")
    public Result<AlertMonitorConfigView> findCurrentConfig() {
        return Result.ok(alertMonitorConfigService.findCurrentConfig());
    }

    @PutMapping
    @Operation(summary = "整体替换当前 Alert 配置")
    public Result<AlertMonitorConfigView> replaceCurrentConfig(@RequestBody AlertMonitorConfigRequest request) {
        return Result.ok(alertMonitorConfigService.replaceCurrentConfig(request));
    }
}
