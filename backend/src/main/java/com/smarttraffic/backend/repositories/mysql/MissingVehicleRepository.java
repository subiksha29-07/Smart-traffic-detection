package com.smarttraffic.backend.repositories.mysql;

import com.smarttraffic.backend.models.mysql.MissingVehicle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MissingVehicleRepository extends JpaRepository<MissingVehicle, Long> {

    List<MissingVehicle> findByStatus(MissingVehicle.MissingStatus status);

    List<MissingVehicle> findByStationId(String stationId);

    Optional<MissingVehicle> findByVehicleNumberAndStatusNot(
            String vehicleNumber, MissingVehicle.MissingStatus status);

    List<MissingVehicle> findByReportedBy(String reportedBy);
    List<MissingVehicle> findByOwnerEmail(String ownerEmail);

    Optional<MissingVehicle> findByVehicleNumberAndStatusIn(String vehicleNumber, List<MissingVehicle.MissingStatus> statuses);

    // Watchlist: all active (unsolved) cases — exclude CLOSED
    List<MissingVehicle> findByStatusNot(MissingVehicle.MissingStatus status);
}
