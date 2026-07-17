-- Apply to existing databases that were created before the custody flow.
ALTER TABLE missing_vehicles
  MODIFY status ENUM('REPORTED','INVESTIGATING','FOUND','TRANSFERRED','READY_FOR_COLLECTION','CLOSED') DEFAULT 'REPORTED',
  ADD COLUMN found_at TIMESTAMP NULL,
  ADD COLUMN found_by_officer_id VARCHAR(50),
  ADD COLUMN found_station_id VARCHAR(50),
  ADD COLUMN found_undo_until TIMESTAMP NULL,
  ADD COLUMN transferred_at TIMESTAMP NULL,
  ADD COLUMN transferred_by_officer_id VARCHAR(50),
  ADD COLUMN transfer_from_station_id VARCHAR(50),
  ADD COLUMN confirmed_at TIMESTAMP NULL,
  ADD COLUMN confirmed_by_officer_id VARCHAR(50),
  ADD COLUMN collection_code VARCHAR(6),
  ADD COLUMN collection_code_expires_at TIMESTAMP NULL,
  ADD COLUMN collection_code_attempts INT DEFAULT 0;
