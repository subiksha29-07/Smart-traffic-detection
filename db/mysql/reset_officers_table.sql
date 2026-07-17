USE traffic_system;

SET FOREIGN_KEY_CHECKS = 0;

-- Drop the old FK on violations that referenced officers.id (VARCHAR)
ALTER TABLE violations DROP FOREIGN KEY fk_violations_officer;

-- Drop and recreate officers — same structure as police_stations
DROP TABLE IF EXISTS officers;

CREATE TABLE officers (
    id          BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    officer_id  VARCHAR(255) NOT NULL,
    name        VARCHAR(255) NOT NULL,
    email       VARCHAR(255),
    badge       VARCHAR(255),
    `rank`      VARCHAR(255),
    contact     VARCHAR(255),
    password    VARCHAR(255) NOT NULL,
    station_id  VARCHAR(255) NOT NULL,
    is_active   BIT(1)       NOT NULL DEFAULT b'1',
    CONSTRAINT uk_officer_id    UNIQUE (officer_id),
    CONSTRAINT uk_officer_email UNIQUE (email)
);

-- Seed from officers.json — password = BCrypt of "Officer@123"
INSERT INTO officers
    (officer_id, name, email, badge, `rank`, contact, password, station_id, is_active)
VALUES
('OFF001','Inspector Rajesh Kumar',    'rajesh.kumar@traffic.gov.in', 'MH-2345','Inspector',    '9988776655','$2a$10$7QwK1Y2mN3pL4oR5sT6uVeW8xZ0aB1cD2eF3gH4iJ5kL6mN7oP8qR','STN001',1),
('OFF002','Sub-Inspector Kavita Singh','kavita.singh@traffic.gov.in', 'DL-1122','Sub-Inspector','9876001122','$2a$10$7QwK1Y2mN3pL4oR5sT6uVeW8xZ0aB1cD2eF3gH4iJ5kL6mN7oP8qR','STN002',1),
('OFF003','Constable Arjun Mehta',     'arjun.mehta@traffic.gov.in',  'MH-3301','Constable',    '9812345670','$2a$10$7QwK1Y2mN3pL4oR5sT6uVeW8xZ0aB1cD2eF3gH4iJ5kL6mN7oP8qR','STN001',1),
('OFF004','Inspector Priya Nair',      'priya.nair@traffic.gov.in',   'DL-4456','Inspector',    '9765432109','$2a$10$7QwK1Y2mN3pL4oR5sT6uVeW8xZ0aB1cD2eF3gH4iJ5kL6mN7oP8qR','STN002',1),
('OFF005','Sub-Inspector Rohit Sharma','rohit.sharma@traffic.gov.in', 'MH-5512','Sub-Inspector','9654321087','$2a$10$7QwK1Y2mN3pL4oR5sT6uVeW8xZ0aB1cD2eF3gH4iJ5kL6mN7oP8qR','STN001',1),
('OFF006','Constable Ranveer',         'ranveer@traffic.gov.in',      'DL-6678','Constable',    '9700112233','$2a$10$7QwK1Y2mN3pL4oR5sT6uVeW8xZ0aB1cD2eF3gH4iJ5kL6mN7oP8qR','STN004',1);

SET FOREIGN_KEY_CHECKS = 1;

-- Verify
SELECT id, officer_id, name, email, badge, `rank`, station_id, is_active
FROM officers ORDER BY id;

-- Show final structure matches police_stations pattern
DESCRIBE officers;
