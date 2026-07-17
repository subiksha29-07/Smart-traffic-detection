package com.smarttraffic.backend.repositories.mysql;

import com.smarttraffic.backend.models.mysql.Officer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OfficerRepository extends JpaRepository<Officer, Long> {

    Optional<Officer> findByOfficerId(String officerId);

    Optional<Officer> findByEmail(String email);

    Optional<Officer> findByContact(String contact);

    List<Officer> findByStationId(String stationId);

    boolean existsByOfficerId(String officerId);

    boolean existsByEmail(String email);
}
