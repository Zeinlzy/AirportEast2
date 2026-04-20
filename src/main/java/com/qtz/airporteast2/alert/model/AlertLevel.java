package com.qtz.airporteast2.alert.model;

import com.qtz.airporteast2.alert.exception.AlertModuleException;

import java.math.BigDecimal;
import java.util.List;

public enum AlertLevel {

    RED(new BigDecimal("0"), "红色预警", true),
    ORANGE(new BigDecimal("0.5"), "橙色预警", true),
    YELLOW(new BigDecimal("1"), "黄色预警", true),
    BLUE(new BigDecimal("1.5"), "蓝色预警", true),
    NORMAL(new BigDecimal("2"), "正常", false);

    private final BigDecimal code;
    private final String text;
    private final boolean abnormal;

    AlertLevel(BigDecimal code, String text, boolean abnormal) {
        this.code = code;
        this.text = text;
        this.abnormal = abnormal;
    }

    public BigDecimal getCode() {
        return code;
    }

    public String getText() {
        return text;
    }

    public boolean isAbnormal() {
        return abnormal;
    }

    public static AlertLevel fromCode(BigDecimal code) {
        if (code == null) {
            throw AlertModuleException.badRequest(
                    "ALERT_LEVEL_REQUIRED",
                    "AlertLevel 不能为空",
                    List.of("第三方告警接口未返回有效 AlertLevel"),
                    "请检查第三方告警接口返回字段"
            );
        }
        for (AlertLevel value : values()) {
            if (value.code.compareTo(code.stripTrailingZeros()) == 0 || value.code.compareTo(code) == 0) {
                return value;
            }
        }
        throw AlertModuleException.badRequest(
                "ALERT_LEVEL_UNSUPPORTED",
                "不支持的 AlertLevel: " + code.toPlainString(),
                List.of("仅支持 0、0.5、1、1.5、2"),
                "请核对第三方告警接口返回值"
        );
    }
}
