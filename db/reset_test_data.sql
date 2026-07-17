-- ============================================================
-- Smart Traffic Violation — Test Data Reset Script
-- Clears all transactional data, keeps reference/seed data
-- ============================================================
USE traffic_system;

SET FOREIGN_KEY_CHECKS = 0;

-- Transactional tables
TRUNCATE TABLE payments;
TRUNCATE TABLE paid_fines;
TRUNCATE TABLE unpaid_fines;
TRUNCATE TABLE violations;
TRUNCATE TABLE missing_vehicles;
TRUNCATE TABLE otp_store;

SET FOREIGN_KEY_CHECKS = 1;

-- ── MongoDB reset (run separately in mongosh) ──────────────────────────
-- use traffic_logs
-- db.logs.deleteMany({})        ← audit/activity logs
-- db.evidence.deleteMany({})
-- db.violations.deleteMany({})
-- ────────────────────────────────────────────────────────────────────────

-- Confirm
SELECT 'payments'        AS tbl, COUNT(*) AS row_count FROM payments
UNION ALL
SELECT 'paid_fines',     COUNT(*) FROM paid_fines
UNION ALL
SELECT 'unpaid_fines',   COUNT(*) FROM unpaid_fines
UNION ALL
SELECT 'violations',     COUNT(*) FROM violations
UNION ALL
SELECT 'missing_vehicles', COUNT(*) FROM missing_vehicles
UNION ALL
SELECT 'otp_store',      COUNT(*) FROM otp_store;
