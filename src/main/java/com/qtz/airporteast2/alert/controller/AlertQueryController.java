package com.qtz.airporteast2.alert.controller;

import com.qtz.airporteast2.alert.model.AlertPageResponse;
import com.qtz.airporteast2.alert.model.AlertPointStatusView;
import com.qtz.airporteast2.alert.model.AlertPollLogRecord;
import com.qtz.airporteast2.alert.model.AlertSmsLogRecord;
import com.qtz.airporteast2.alert.service.AlertQueryService;
import com.qtz.airporteast2.data.model.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/alert")
@ConditionalOnProperty(name = "alert.module.enabled", havingValue = "true")
@Tag(name = "Alert 查询", description = "查询 Alert 当前状态、轮询日志和短信日志")
public class AlertQueryController {

    private final AlertQueryService alertQueryService;

    public AlertQueryController(AlertQueryService alertQueryService) {
        this.alertQueryService = alertQueryService;
    }

    @GetMapping("/points/status")
    @Operation(summary = "分页查看测点当前状态")
    public Result<AlertPageResponse<AlertPointStatusView>> pagePointStatus(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "pageSize", defaultValue = "20") int pageSize) {
        return Result.ok(alertQueryService.pagePointStatus(page, pageSize));
    }

    @GetMapping("/polls")
    @Operation(summary = "查看最近轮询执行记录")
    public Result<List<AlertPollLogRecord>> listPolls(
            @RequestParam(name = "limit", defaultValue = "20") int limit) {
        return Result.ok(alertQueryService.listRecentPolls(limit));
    }

    @GetMapping("/sms-logs")
    @Operation(summary = "查看最近短信发送记录")
    public Result<List<AlertSmsLogRecord>> listSmsLogs(
            @RequestParam(name = "limit", defaultValue = "50") int limit) {
        return Result.ok(alertQueryService.listRecentSmsLogs(limit));
    }
}
