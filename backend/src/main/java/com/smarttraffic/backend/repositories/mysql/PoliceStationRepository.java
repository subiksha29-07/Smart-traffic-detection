package com.smarttraffic.backend.repositories.mysql;

import com.smarttraffic.backend.models.mysql.PoliceStation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface PoliceStationRepository extends JpaRepository<PoliceStation, Long> {
    Optional<PoliceStation> findByStationId(String stationId);
    boolean existsByStationId(String stationId);
}
