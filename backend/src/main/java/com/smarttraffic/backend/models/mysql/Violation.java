package com.smarttraffic.backend.models.mysql;

import com.smarttraffic.backend.utils.ViolationRecommendationService;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Central violation table.
 *
 * Payment flow:
 *   PENDING  → citizen pays before dueDate  → PAID
 *   PENDING  → dueDate passes (unpaid)       → NOT_PAID → routed to police station
 */
@Entity
@Table(name = "violations")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class Violation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // ── Vehicle info ──────────────────────────────────────────
    @Column(nullable = false)
    private String vehicleNumber;

    /** Fetched from vehicles table at violation creation */
    private String ownerName;

    /** Fetched from vehicles table at violation creation */
    private String ownerEmail;

    /** Fetched from vehicles table at violation creation */
    private String ownerContact;

    // ── Violation details ─────────────────────────────────────
    @Column(nullable = false)
    private String violationType;

    @Column(nullable = false)
    private BigDecimal fineAmount;

    private String location;

    // ── Payment status ────────────────────────────────────────
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private PaymentStatus paymentStatus = PaymentStatus.PENDING;

    /** 7 days from violationDate — scheduler marks NOT_PAID after this */
    @Builder.Default
    private LocalDateTime dueDate = LocalDateTime.now().plusDays(7);

    // ── Timestamps ────────────────────────────────────────────
    @Builder.Default
    private LocalDateTime violationDate = LocalDateTime.now();

    private String evidenceId;

    /** Runtime-only personalized recommendation supplied by Gemini when available. */
    @Transient
    private String recommendation;

    /** Computed guidance included in API responses without altering the database schema. */
    @Transient
    public String getRecommendation() {
        return recommendation != null && !recommendation.isBlank()
                ? recommendation
                : ViolationRecommendationService.getRecommendation(violationType).text();
    }

    @Transient
    public String getRecommendationLawReference() {
        return ViolationRecommendationService.getRecommendation(violationType).lawReference();
    }

    public enum PaymentStatus {
        PENDING,   // awaiting payment (within due date)
        UNPAID,    // active unpaid fine
        PAID,      // paid by citizen
        NOT_PAID   // past due date, unpaid and visible to police
    }
}
