package com.smarttraffic.backend.models.mysql;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "unpaid_fines")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UnpaidFine {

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
    private String officerId;
    private String stationId;
    private LocalDateTime dueDate;
    private LocalDateTime violationDate;
    private LocalDateTime movedAt;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private ActionStatus status = ActionStatus.PENDING_ACTION;

    private String officerNotes;

    public enum ActionStatus {
        PENDING_ACTION,
        INVESTIGATING,
        RESOLVED
    }
}
