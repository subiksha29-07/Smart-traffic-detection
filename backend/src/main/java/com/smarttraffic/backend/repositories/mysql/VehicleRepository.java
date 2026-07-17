package com.smarttraffic.backend.repositories.mysql;

import com.smarttraffic.backend.models.mysql.Vehicle;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface VehicleRepository extends JpaRepository<Vehicle, Long> {

    Optional<Vehicle> findByVehicleNumber(String vehicleNumber);

    boolean existsByVehicleNumber(String vehicleNumber);

    List<Vehicle> findByOwnerEmail(String ownerEmail);

    List<Vehicle> findByIsMissingTrue();
}
