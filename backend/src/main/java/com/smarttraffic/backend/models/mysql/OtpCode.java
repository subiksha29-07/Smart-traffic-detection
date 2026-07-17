package com.smarttraffic.backend.models.mysql;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "otp_store",
       indexes = {
           @Index(name = "idx_otp_email_role", columnList = "email, role"),
           @Index(name = "idx_otp_expiry",     columnList = "expiry")
       })
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class OtpCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String email;

    @Column(nullable = false, length = 6)
    private String otp;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false)
    private UserType userType;

    /** Reference to users.id, officers.id, or admin.id. Stored as text because officer IDs are string codes. */
    @Column(length = 50)
    private String referenceId;

    @Column(name = "expiry", nullable = false)
    private LocalDateTime expiresAt;

    /**
     * Use a plain boolean field name (not isUsed) to avoid Lombok/JPA getter naming conflicts.
     * Lombok @Data generates isUsed() for "isUsed" field, which confuses JPA column mapping.
     */
    @Column(name = "is_used", nullable = false)
    @Builder.Default
    private boolean used = false;

    @Column(name = "created_at", updatable = false)
    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();

    public enum UserType { CITIZEN, OFFICER, ADMIN }
}
