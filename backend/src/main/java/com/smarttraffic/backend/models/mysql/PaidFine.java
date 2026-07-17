package com.smarttraffic.backend.models.mysql;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "paid_fines")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaidFine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private Long violationId;

    @Column(nullable = false, length = 20)
    private String vehicleNumber;

    private String ownerName;
    private String ownerEmail;
    private String violationType;
    private BigDecimal fineAmount;
    private String location;
    private LocalDateTime dueDate;
    private LocalDateTime violationDate;
    private LocalDateTime paidAt;
    private String transactionId;
}
