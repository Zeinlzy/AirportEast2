CREATE TABLE IF NOT EXISTS hub_control_point_result (
    id INT AUTO_INCREMENT PRIMARY KEY COMMENT 'primary key',
    point_code VARCHAR(64) NOT NULL COMMENT 'point code',
    coordinate_x DECIMAL(16,4) DEFAULT NULL COMMENT 'coordinate x',
    coordinate_y DECIMAL(16,4) DEFAULT NULL COMMENT 'coordinate y',
    elevation DECIMAL(10,4) DEFAULT NULL COMMENT 'elevation',
    remark VARCHAR(255) DEFAULT NULL COMMENT 'remark',
    UNIQUE KEY uk_hub_control_point_result_point_code (point_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='hub control point result';
