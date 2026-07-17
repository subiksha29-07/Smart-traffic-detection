package com.smarttraffic.backend.repositories.mysql;

import com.smarttraffic.backend.models.mysql.Fine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface FineRepository extends JpaRepository<Fine, Long> {
    Optional<Fine> findByViolationType(String violationType);
}
