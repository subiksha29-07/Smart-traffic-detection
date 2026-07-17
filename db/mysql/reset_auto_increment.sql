-- ============================================================
-- Reset AUTO_INCREMENT counters to remove ID gaps
-- Run this after any bulk delete to keep IDs clean
-- ============================================================
USE traffic_system;

-- ── police_stations ──────────────────────────────────────────
-- Reassign sequential IDs starting from 1
SET @row := 0;
UPDATE police_stations SET id = (@row := @row + 1) ORDER BY id;

-- Reset AUTO_INCREMENT to current max + 1
ALTER TABLE police_stations AUTO_INCREMENT = 1;

-- Verify
SELECT id, station_id, station_name FROM police_stations ORDER BY id;

-- NOTE: officers table uses VARCHAR id (OFF001, OFF002...) 
-- so it has no AUTO_INCREMENT to reset — it's already correct.
