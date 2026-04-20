ALTER TABLE `pile_construction_log`
    ADD COLUMN `planned_start_date` date DEFAULT NULL AFTER `pile_number`,
    ADD COLUMN `planned_end_date` date DEFAULT NULL AFTER `planned_start_date`,
    ADD COLUMN `actual_start_date` date DEFAULT NULL AFTER `planned_end_date`,
    ADD COLUMN `actual_end_date` date DEFAULT NULL AFTER `actual_start_date`,
    ADD COLUMN `status` varchar(32) DEFAULT NULL AFTER `actual_end_date`,
    ADD INDEX `idx_pcl_planned_start_date` (`planned_start_date`),
    ADD INDEX `idx_pcl_planned_end_date` (`planned_end_date`),
    ADD INDEX `idx_pcl_status` (`status`);