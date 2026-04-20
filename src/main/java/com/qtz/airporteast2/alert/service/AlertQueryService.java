package com.qtz.airporteast2.alert.service;

import com.qtz.airporteast2.alert.mapper.AlertPointStateMapper;
import com.qtz.airporteast2.alert.mapper.AlertPollLogMapper;
import com.qtz.airporteast2.alert.mapper.AlertSmsLogMapper;
import com.qtz.airporteast2.alert.model.AlertPageResponse;
import com.qtz.airporteast2.alert.model.AlertPointStatusView;
import com.qtz.airporteast2.alert.model.AlertPollLogRecord;
import com.qtz.airporteast2.alert.model.AlertSmsLogRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@ConditionalOnExpression(
        "'${alert.module.enabled:true}' == 'true' " +
                "and T(org.springframework.util.StringUtils).hasText('${alert.module.datasource.url:}')"
)
public class AlertQueryService {

    private final AlertPointStateMapper alertPointStateMapper;
    private final AlertPollLogMapper alertPollLogMapper;
    private final AlertSmsLogMapper alertSmsLogMapper;

    public AlertQueryService(AlertPointStateMapper alertPointStateMapper,
                             AlertPollLogMapper alertPollLogMapper,
                             AlertSmsLogMapper alertSmsLogMapper) {
        this.alertPointStateMapper = alertPointStateMapper;
        this.alertPollLogMapper = alertPollLogMapper;
        this.alertSmsLogMapper = alertSmsLogMapper;
    }

    public AlertPageResponse<AlertPointStatusView> pagePointStatus(int page, int pageSize) {
        int normalizedPage = Math.max(page, 0);
        int normalizedPageSize = Math.max(1, Math.min(pageSize, 200));
        long total = alertPointStateMapper.countAll();
        List<AlertPointStatusView> items = alertPointStateMapper.selectPage(normalizedPage * normalizedPageSize, normalizedPageSize);
        return new AlertPageResponse<>(total, items);
    }

    public List<AlertPollLogRecord> listRecentPolls(int limit) {
        return alertPollLogMapper.selectRecent(normalizeLimit(limit, 100));
    }

    public List<AlertSmsLogRecord> listRecentSmsLogs(int limit) {
        return alertSmsLogMapper.selectRecent(normalizeLimit(limit, 200));
    }

    private int normalizeLimit(int limit, int max) {
        return Math.max(1, Math.min(limit, max));
    }
}
