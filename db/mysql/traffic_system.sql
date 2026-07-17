-- ============================================================
-- Smart Traffic Violation System — Full DB Schema
-- ============================================================

CREATE DATABASE IF NOT EXISTS traffic_system;
USE traffic_system;

-- ============================================================
-- 1. USERS (Citizens)
--    OTP is NOT stored here — see otp_store table
-- ============================================================
CREATE TABLE IF NOT EXISTS users (
    id          BIGINT        AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(100)  NOT NULL,
    email       VARCHAR(100)  NOT NULL UNIQUE,
    password    VARCHAR(255)  NOT NULL,
    phone       VARCHAR(10)   NOT NULL,
    aadhaar     VARCHAR(12),
    is_verified BOOLEAN       DEFAULT FALSE
    -- ⚠️ NO otp / otp_expiry / created_at — OTP is in otp_store table
);

-- ============================================================
-- 2. ADMIN (single row enforced by trigger)
-- ============================================================
CREATE TABLE IF NOT EXISTS admin (
    id          INT           NOT NULL DEFAULT 1,
    custom_id   VARCHAR(20)   NOT NULL DEFAULT 'A101',
    name        VARCHAR(100)  NOT NULL,
    email       VARCHAR(100)  NOT NULL UNIQUE,
    password    VARCHAR(255)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT chk_admin_id CHECK (id = 1)
);

DELIMITER $$
DROP TRIGGER IF EXISTS trg_block_multiple_admins$$
CREATE TRIGGER trg_block_multiple_admins
BEFORE INSERT ON admin
FOR EACH ROW
BEGIN
    IF (SELECT COUNT(*) FROM admin) >= 1 THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Only one admin is allowed';
    END IF;
END$$
DELIMITER ;

-- Seed default admin: email=admin@traffic.com / password=Admin@123
INSERT IGNORE INTO admin (id, custom_id, name, email, password)
VALUES (1, 'A101', 'System Admin', 'admin@traffic.com',
        '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy');

-- ============================================================
-- 3. POLICE STATIONS (synced from fake API)
-- ============================================================
CREATE TABLE IF NOT EXISTS police_stations (
    id           BIGINT        AUTO_INCREMENT PRIMARY KEY,
    station_id   VARCHAR(255)  NOT NULL UNIQUE,
    station_name VARCHAR(255)  NOT NULL,
    city         VARCHAR(255),
    state        VARCHAR(255),
    contact      VARCHAR(255),
    jurisdiction VARCHAR(255)
    -- ⚠️ NO created_at
);

-- ============================================================
-- 4. OFFICERS (synced from fake API)
--    Same pattern as police_stations
--    OTP is NOT stored here — see otp_codes table
-- ============================================================
CREATE TABLE IF NOT EXISTS officers (
    id          BIGINT        AUTO_INCREMENT PRIMARY KEY,
    officer_id  VARCHAR(255)  NOT NULL,
    name        VARCHAR(255)  NOT NULL,
    email       VARCHAR(255)  UNIQUE,
    badge       VARCHAR(255),
    `rank`      VARCHAR(255),
    contact     VARCHAR(255),
    station_id  VARCHAR(255)  NOT NULL,
    is_active   BIT(1)        NOT NULL DEFAULT b'1',
    -- ⚠️ NO otp / otp_expiry / created_at — OTP is in otp_store table
    CONSTRAINT uk_officer_id    UNIQUE (officer_id),
    CONSTRAINT uk_officer_email UNIQUE (email)
);

-- ============================================================
-- 5. OTP STORE
--    Single table for ALL OTPs — citizens, officers, admin
--    Every login/register OTP goes here and ONLY here
-- ============================================================
CREATE TABLE IF NOT EXISTS otp_store (
    id           BIGINT        AUTO_INCREMENT PRIMARY KEY,
    email        VARCHAR(100)  NOT NULL,
    otp          VARCHAR(6)    NOT NULL,
    expiry       DATETIME      NOT NULL,
    reference_id VARCHAR(50),               -- user_id / officer_id / admin_id
    role         ENUM('CITIZEN','OFFICER','ADMIN') NOT NULL,
    is_used      BIT(1)        NOT NULL DEFAULT b'0',
    created_at   DATETIME(6),
    INDEX idx_otp_email_role (email, role),
    INDEX idx_otp_expiry     (expiry)
);

-- ============================================================
-- 6. VEHICLES (from RTO fake API + citizen added)
-- ============================================================
CREATE TABLE IF NOT EXISTS vehicles (
    id                BIGINT      AUTO_INCREMENT PRIMARY KEY,
    vehicle_number    VARCHAR(20) NOT NULL UNIQUE,
    owner_name        VARCHAR(100),
    owner_contact     VARCHAR(10),
    vehicle_type      VARCHAR(50),
    registration_date DATE,
    insurance_valid   BOOLEAN     DEFAULT FALSE,
    puc_valid         BOOLEAN     DEFAULT FALSE,
    user_id           BIGINT,
    is_missing        BOOLEAN     DEFAULT FALSE,
    created_at        TIMESTAMP   DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(id)
);

-- ============================================================
-- 7. VIOLATIONS
-- ============================================================
CREATE TABLE IF NOT EXISTS fines (
    id             BIGINT        AUTO_INCREMENT PRIMARY KEY,
    violation_type VARCHAR(100)  NOT NULL UNIQUE,
    amount         DECIMAL(10,2) NOT NULL
);

INSERT INTO fines (violation_type, amount) VALUES
('NO_HELMET', 500.00),
('SIGNAL_JUMPING', 1500.00),
('TRIPLE_RIDING', 500.00),
('OVERSPEED', 1000.00),
('WRONG_SIDE', 500.00),
('NO_SEATBELT', 500.00),
('MOBILE_WHILE_DRIVING', 1000.00),
('OVERLOADING', 500.00)
ON DUPLICATE KEY UPDATE amount = VALUES(amount);

CREATE TABLE IF NOT EXISTS violations (
    id             BIGINT          AUTO_INCREMENT PRIMARY KEY,
    vehicle_number VARCHAR(20)     NOT NULL,
    owner_name     VARCHAR(100),
    owner_email    VARCHAR(100),
    owner_contact  VARCHAR(20),
    violation_type VARCHAR(100)    NOT NULL,
    fine_amount    DECIMAL(10,2)   NOT NULL,
    location       VARCHAR(200),
    payment_status ENUM('PENDING','UNPAID','PAID','NOT_PAID') DEFAULT 'PENDING',
    due_date       TIMESTAMP       NULL,
    violation_date TIMESTAMP       DEFAULT CURRENT_TIMESTAMP,
    evidence_id    VARCHAR(100)
);

-- ============================================================
-- 8. PAID FINES
-- ============================================================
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
    due_date       TIMESTAMP NULL,
    violation_date TIMESTAMP NULL,
    paid_at        TIMESTAMP NULL,
    transaction_id VARCHAR(100)
);

-- ============================================================
-- 9. UNPAID FINES
-- ============================================================
CREATE TABLE IF NOT EXISTS unpaid_fines (
    id             BIGINT        AUTO_INCREMENT PRIMARY KEY,
    violation_id   BIGINT        NOT NULL UNIQUE,
    vehicle_number VARCHAR(20)   NOT NULL,
    owner_name     VARCHAR(100),
    owner_email    VARCHAR(100),
    violation_type VARCHAR(100),
    fine_amount    DECIMAL(10,2),
    location       VARCHAR(200),
    due_date       TIMESTAMP NULL,
    violation_date TIMESTAMP NULL,
    moved_at       TIMESTAMP NULL,
    status         ENUM('PENDING_ACTION','INVESTIGATING','RESOLVED') DEFAULT 'PENDING_ACTION',
    officer_notes  TEXT
);

-- ============================================================
-- 10. MISSING VEHICLES
-- ============================================================
CREATE TABLE IF NOT EXISTS missing_vehicles (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    vehicle_number   VARCHAR(20) NOT NULL,
    owner_name       VARCHAR(100),
    owner_email      VARCHAR(100),
    owner_contact    VARCHAR(20),
    vehicle_type     VARCHAR(50),
    reported_by      VARCHAR(50),
    reported_by_role ENUM('CITIZEN','OFFICER'),
    status           ENUM('REPORTED','INVESTIGATING','FOUND','TRANSFERRED','READY_FOR_COLLECTION','CLOSED') DEFAULT 'REPORTED',
    station_id       VARCHAR(255),
    officer_notes    TEXT,
    reported_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    found_at         TIMESTAMP NULL,
    found_by_officer_id VARCHAR(50),
    found_station_id VARCHAR(50),
    found_undo_until TIMESTAMP NULL,
    transferred_at   TIMESTAMP NULL,
    transferred_by_officer_id VARCHAR(50),
    transfer_from_station_id VARCHAR(50),
    confirmed_at     TIMESTAMP NULL,
    confirmed_by_officer_id VARCHAR(50),
    collection_code  VARCHAR(6),
    collection_code_expires_at TIMESTAMP NULL,
    collection_code_attempts INT DEFAULT 0,
    resolved_at      TIMESTAMP NULL
);

-- ============================================================
-- 11. PAYMENTS
-- ============================================================
CREATE TABLE IF NOT EXISTS payments (
    id             BIGINT         AUTO_INCREMENT PRIMARY KEY,
    violation_id   BIGINT         NOT NULL,
    user_id        BIGINT,
    amount         DECIMAL(10,2)  NOT NULL,
    payment_method ENUM('UPI','CARD','NET_BANKING','CASH') NOT NULL,
    transaction_id VARCHAR(100)   UNIQUE,
    status         ENUM('SUCCESS','FAILED','PENDING') DEFAULT 'PENDING',
    paid_at        TIMESTAMP      DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (violation_id) REFERENCES violations(id),
    FOREIGN KEY (user_id)      REFERENCES users(id)
);

ALTER TABLE violations
  DROP COLUMN description,
  DROP COLUMN officer_id,
  DROP COLUMN station_id,
  DROP COLUMN payment_date,
  DROP COLUMN status;

TRUNCATE TABLE missing_vehicles;

SET FOREIGN_KEY_CHECKS = 0;

TRUNCATE TABLE payments;
TRUNCATE TABLE violations;

SET FOREIGN_KEY_CHECKS = 1;

select * from paid_fines;
select * from unpaid_fines;
select * from vehicles;
select * from police_stations;
select * from officers;
select * from otp_store;
select * from violations;
select * from payments;
select * from missing_vehicles;
select * from fines;
select * from users;

DROP TABLE fines;
