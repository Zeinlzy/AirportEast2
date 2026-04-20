CREATE TABLE IF NOT EXISTS alert_poll_log (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    project_id INT NULL,
    project_name VARCHAR(255) NULL,
    status VARCHAR(32) NOT NULL,
    point_count INT NOT NULL DEFAULT 0,
    abnormal_count INT NOT NULL DEFAULT 0,
    sms_success_count INT NOT NULL DEFAULT 0,
    sms_failure_count INT NOT NULL DEFAULT 0,
    error_message TEXT NULL,
    started_at DATETIME(3) NOT NULL,
    finished_at DATETIME(3) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
);
