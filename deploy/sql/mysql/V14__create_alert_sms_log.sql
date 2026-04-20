CREATE TABLE IF NOT EXISTS alert_sms_log (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    mps_id VARCHAR(128) NOT NULL,
    point_name VARCHAR(255) NULL,
    phone_number VARCHAR(64) NOT NULL,
    alert_level DECIMAL(4,1) NOT NULL,
    alert_level_text VARCHAR(32) NOT NULL,
    template_code VARCHAR(128) NULL,
    template_params_json LONGTEXT NULL,
    send_status VARCHAR(32) NOT NULL,
    response_code VARCHAR(64) NULL,
    response_message TEXT NULL,
    sent_at DATETIME(3) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
);
