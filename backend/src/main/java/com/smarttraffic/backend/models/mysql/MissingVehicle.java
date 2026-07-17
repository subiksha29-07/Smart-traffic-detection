package com.smarttraffic.backend.models.mysql;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * Dedicated missing vehicle table.
 *
 * Citizens report missing vehicles → stored here.
 * Police view and manage all missing vehicle reports.
 */
@Entity
@Table(name = "missing_vehicles")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class MissingVehicle {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String vehicleNumber;

    /** Fetched from vehicles table */
    private String ownerName;
    private String ownerEmail;
    private String ownerContact;
    private String vehicleType;

    /** Who reported — citizen or officer ID */
    private String reportedBy;

    @Enumerated(EnumType.STRING)
    private ReportedByRole reportedByRole;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private MissingStatus status = MissingStatus.REPORTED;

    private String stationId;       // assigned police station
    private String officerNotes;    // police remarks

    @Builder.Default
    private LocalDateTime reportedAt = LocalDateTime.now();

    private LocalDateTime foundAt;
    private String foundByOfficerId;
    private String foundStationId;
    private LocalDateTime foundUndoUntil;
    private LocalDateTime transferredAt;
    private String transferredByOfficerId;
    private String transferFromStationId;
    private LocalDateTime confirmedAt;
    private String confirmedByOfficerId;
    private LocalDateTime collectionCodeExpiresAt;
    private String collectionCode;
    @Builder.Default
    private Integer collectionCodeAttempts = 0;
    private LocalDateTime resolvedAt;

    public enum MissingStatus { REPORTED, INVESTIGATING, FOUND, TRANSFERRED, READY_FOR_COLLECTION, CLOSED }
    public enum ReportedByRole { CITIZEN, OFFICER }
}
