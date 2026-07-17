USE traffic_system;

-- Default admin credentials: admin@traffic.com / Admin@123
-- BCrypt hash of "Admin@123"
INSERT IGNORE INTO admin (id, custom_id, name, email, password)
VALUES (
  1,
  'A101',
  'System Admin',
  'admin@traffic.com',
  '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy'
);
