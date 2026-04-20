package com.qtz.airporteast2.alert.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qtz.airporteast2.alert.config.AlertModuleProperties;
import com.qtz.airporteast2.alert.model.AlertPointStateRecord;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class AlertPollingServiceTest {

    @Test
    void shouldNotifyRespectsCooldownAfterNormalOscillation() throws Exception {
        AlertModuleProperties properties = new AlertModuleProperties();
        properties.getNotification().setCooldownMs(60000L);
        AlertPollingService service = newService(properties);

        AlertPointStateRecord existing = new AlertPointStateRecord();
        existing.setLastNotifiedLevel(null);
        existing.setLastNotifiedAt(LocalDateTime.now().minusSeconds(30));

        assertFalse(shouldNotify(service, existing, abnormalState()));

        existing.setLastNotifiedAt(LocalDateTime.now().minusSeconds(90));

        assertTrue(shouldNotify(service, existing, abnormalState()));
    }

    private AlertPollingService newService(AlertModuleProperties properties) {
        return new AlertPollingService(
                mock(AlertMonitorConfigService.class),
                mock(AlertOutsideWebApiClient.class),
                mock(com.qtz.airporteast2.alert.mapper.AlertPointStateMapper.class),
                mock(com.qtz.airporteast2.alert.mapper.AlertPollLogMapper.class),
                mock(AlertNotificationService.class),
                new ObjectMapper(),
                properties
        );
    }

    private AlertPointStateRecord abnormalState() {
        AlertPointStateRecord current = new AlertPointStateRecord();
        current.setAbnormal(true);
        current.setAlertLevel(BigDecimal.valueOf(2));
        return current;
    }

    private boolean shouldNotify(AlertPollingService service,
                                 AlertPointStateRecord existing,
                                 AlertPointStateRecord current) throws Exception {
        Method method = AlertPollingService.class.getDeclaredMethod(
                "shouldNotify",
                AlertPointStateRecord.class,
                AlertPointStateRecord.class
        );
        method.setAccessible(true);
        return (boolean) method.invoke(service, existing, current);
    }
}
