USE traffic_system;

CREATE TABLE IF NOT EXISTS fines (
    id             BIGINT        AUTO_INCREMENT PRIMARY KEY,
    violation_type VARCHAR(100)  NOT NULL UNIQUE,
    amount         DECIMAL(10,2) NOT NULL
);

INSERT INTO fines (violation_type, amount) VALUES
('NO_HELMET', 1000.00),
('Signal Jumping', 1500.00),
('SIGNAL_JUMPING', 1500.00),
('TRIPLE_RIDING', 1000.00),
('OVERSPEED', 2000.00),
('UNKNOWN', 500.00)
ON DUPLICATE KEY UPDATE amount = VALUES(amount);

CREATE TABLE IF NOT EXISTS paid_fines (
    id             BIGINT        AUTO_INCREMENT PRIMARY KEY,
    violation_id   BIGINT        NOT NULL UNIQUE,
    vehicle_number VARCHAR(20)   NOT NULL,
    owner_name     VARCHAR(100),
    owner_email    VARCHAR(100),
    violation_type VARCHAR(100),
    fine_amount    DECIMAL(10,2),
    location       VARCHAR(200),
    officer_id     VARCHAR(255),
    station_id     VARCHAR(255),
    due_date       DATETIME NULL,
    violation_date DATETIME NULL,
    paid_at        DATETIME NULL,
    transaction_id VARCHAR(100)
);

CREATE TABLE IF NOT EXISTS unpaid_fines (
    id             BIGINT        AUTO_INCREMENT PRIMARY KEY,
    violation_id   BIGINT        NOT NULL UNIQUE,
    vehicle_number VARCHAR(20)   NOT NULL,
    owner_name     VARCHAR(100),
    owner_email    VARCHAR(100),
    violation_type VARCHAR(100),
    fine_amount    DECIMAL(10,2),
    location       VARCHAR(200),
    officer_id     VARCHAR(255),
    station_id     VARCHAR(255),
    due_date       DATETIME NULL,
    violation_date DATETIME NULL,
    moved_at       DATETIME NULL,
    status         ENUM('PENDING_ACTION','INVESTIGATING','RESOLVED') DEFAULT 'PENDING_ACTION',
    officer_notes  TEXT
);

CREATE TABLE IF NOT EXISTS missing_vehicles (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    vehicle_number   VARCHAR(20) NOT NULL,
    owner_name       VARCHAR(100),
    owner_email      VARCHAR(100),
    owner_contact    VARCHAR(20),
    vehicle_type     VARCHAR(50),
    reported_by      VARCHAR(50),
    reported_by_role ENUM('CITIZEN','OFFICER'),
    status           ENUM('REPORTED','INVESTIGATING','FOUND','CLOSED') DEFAULT 'REPORTED',
    station_id       VARCHAR(255),
    officer_notes    TEXT,
    reported_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    resolved_at      DATETIME NULL
);

SET @sql := IF(
    EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'violations' AND COLUMN_NAME = 'owner_name'
    ),
    'SELECT ''violations.owner_name already exists''',
    'ALTER TABLE violations ADD COLUMN owner_name VARCHAR(100) NULL AFTER vehicle_number'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql := IF(
    EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'violations' AND COLUMN_NAME = 'owner_email'
    ),
    'SELECT ''violations.owner_email already exists''',
    'ALTER TABLE violations ADD COLUMN owner_email VARCHAR(100) NULL AFTER owner_name'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql := IF(
    EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'violations' AND COLUMN_NAME = 'payment_status'
    ),
    'SELECT ''violations.payment_status already exists''',
    'ALTER TABLE violations ADD COLUMN payment_status ENUM(''PENDING'',''UNPAID'',''PAID'',''NOT_PAID'') DEFAULT ''PENDING'' AFTER status'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

ALTER TABLE violations MODIFY COLUMN payment_status ENUM('PENDING','UNPAID','PAID','NOT_PAID') DEFAULT 'PENDING';

SET @sql := IF(
    EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'violations' AND COLUMN_NAME = 'due_date'
    ),
    'SELECT ''violations.due_date already exists''',
    'ALTER TABLE violations ADD COLUMN due_date DATETIME NULL AFTER payment_status'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

UPDATE violations
SET payment_status = COALESCE(payment_status, 'PENDING')
WHERE payment_status IS NULL;
