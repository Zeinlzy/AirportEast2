CREATE TABLE IF NOT EXISTS control_points_config (
    id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT 'primary key',
    data_json LONGTEXT NOT NULL COMMENT 'control points config json'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='control points config';
