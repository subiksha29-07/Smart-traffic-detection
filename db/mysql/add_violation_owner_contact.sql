-- Adds the fake-RTO owner's phone number to existing violation records.
SET @sql := IF(
    EXISTS (SELECT 1 FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'violations' AND COLUMN_NAME = 'owner_contact'),
    'SELECT ''violations.owner_contact already exists''',
    'ALTER TABLE violations ADD COLUMN owner_contact VARCHAR(20) NULL AFTER owner_email'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
