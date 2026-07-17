package com.smarttraffic.backend.repositories.mysql;

import com.smarttraffic.backend.models.mysql.PaidFine;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaidFineRepository extends JpaRepository<PaidFine, Long> {
    boolean existsByViolationId(Long violationId);
}
