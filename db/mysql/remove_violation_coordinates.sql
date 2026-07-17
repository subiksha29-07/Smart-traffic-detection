-- Safe one-time migration for MySQL versions without DROP COLUMN IF EXISTS.
SET @sql := IF(
    EXISTS (SELECT 1 FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'violations' AND COLUMN_NAME = 'latitude'),
    'ALTER TABLE violations DROP COLUMN latitude',
    'SELECT ''violations.latitude already removed'''
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql := IF(
    EXISTS (SELECT 1 FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'violations' AND COLUMN_NAME = 'longitude'),
    'ALTER TABLE violations DROP COLUMN longitude',
    'SELECT ''violations.longitude already removed'''
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
