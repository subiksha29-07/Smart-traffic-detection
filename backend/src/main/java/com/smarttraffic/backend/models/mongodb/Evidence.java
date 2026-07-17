package com.smarttraffic.backend.models.mongodb;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import java.time.LocalDateTime;

@Document(collection = "evidence")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class Evidence {

    @Id
    private String id;

    private String violationId;
    private String vehicleNumber;
    private String imageBase64;
    private String imageUrl;
    private String detectedPlate;

    // AI Verification Results
    private boolean blurCheckPassed;
    private boolean brightnessCheckPassed;
    private boolean tamperingCheckPassed;
    private double confidenceScore;
    private String aiStatus;   // VERIFIED, REJECTED, NEEDS_REVIEW

    @Builder.Default
    private String reviewStatus = "PENDING"; // PENDING, APPROVED, REJECTED
    private String reviewNote;
    private String reviewedBy;
    private LocalDateTime reviewedAt;

    private String uploadedBy;
    @Builder.Default
    private LocalDateTime capturedAt = LocalDateTime.now();
}
