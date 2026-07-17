package com.smarttraffic.backend.repositories.mysql;

import com.smarttraffic.backend.models.mysql.UnpaidFine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UnpaidFineRepository extends JpaRepository<UnpaidFine, Long> {
    boolean existsByViolationId(Long violationId);
    Optional<UnpaidFine> findByViolationId(Long violationId);
    List<UnpaidFine> findByVehicleNumber(String vehicleNumber);
    List<UnpaidFine> findByStationId(String stationId);
}
