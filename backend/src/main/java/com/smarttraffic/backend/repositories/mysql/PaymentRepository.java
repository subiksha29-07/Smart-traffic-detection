package com.smarttraffic.backend.repositories.mysql;

import com.smarttraffic.backend.models.mysql.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
    List<Payment> findByUserId(Long userId);
    Optional<Payment> findByTransactionId(String transactionId);
    List<Payment> findByViolationId(Long violationId);
}
