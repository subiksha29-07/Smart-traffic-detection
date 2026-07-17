USE traffic_system;

SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS officers;

CREATE TABLE officers (
  id          BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
  officer_id  VARCHAR(20)  NOT NULL,
  name        VARCHAR(100) NOT NULL,
  email       VARCHAR(100),
  badge       VARCHAR(20),
  contact     VARCHAR(10),
  station_id  VARCHAR(20)  NOT NULL,
  is_active   BIT(1)       NOT NULL DEFAULT b'1',
  `rank`      VARCHAR(50),
  CONSTRAINT uk_officer_id    UNIQUE (officer_id),
  CONSTRAINT uk_officer_email UNIQUE (email)
);

INSERT INTO officers (officer_id, name, email, badge, contact, station_id, is_active, `rank`) VALUES
('OFF001','Inspector Rajesh Kumar',    'rajesh.kumar@traffic.gov.in', 'MH-2345','9988776655','STN001',1,'Inspector'),
('OFF002','Sub-Inspector Kavita Singh','kavita.singh@traffic.gov.in', 'DL-1122','9876001122','STN002',1,'Sub-Inspector'),
('OFF003','Constable Arjun Mehta',     'arjun.mehta@traffic.gov.in',  'MH-3301','9812345670','STN001',1,'Constable'),
('OFF004','Inspector Priya Nair',      'priya.nair@traffic.gov.in',   'DL-4456','9765432109','STN002',1,'Inspector'),
('OFF005','Sub-Inspector Rohit Sharma','rohit.sharma@traffic.gov.in', 'MH-5512','9654321087','STN001',1,'Sub-Inspector'),
('OFF006','Constable Ranveer',         'ranveer@traffic.gov.in',      'DL-6678','9700110233','STN004',1,'Constable');

SET FOREIGN_KEY_CHECKS = 1;

SELECT id, officer_id, name, email, station_id, `rank` FROM officers ORDER BY id;
