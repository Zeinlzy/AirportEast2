UPDATE `pile_construction_log`
SET
    `actual_start_date` = COALESCE(`actual_start_date`, `pouring_date`),
    `actual_end_date` = COALESCE(`actual_end_date`, `pouring_date`)
WHERE `pouring_date` IS NOT NULL;

UPDATE `pile_construction_log`
SET `status` = CASE
    WHEN `actual_end_date` IS NOT NULL THEN '已完成'
    WHEN `actual_start_date` IS NOT NULL THEN '施工中'
    ELSE '未开始'
END;
