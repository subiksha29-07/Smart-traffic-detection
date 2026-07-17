package com.smarttraffic.backend.models.mongodb;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import java.time.LocalDateTime;

@Document(collection = "ai_results")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class AiResult {

    @Id
    private String id;

    private String evidenceId;
    private String vehicleNumber;
    private String detectedPlate;
    private double plateConfidence;

    private String imageQuality;     // GOOD, BLURRY, DARK, TAMPERED
    private boolean isValid;

    private String violationType;    // detected from image analysis
    private String anprRawResult;    // raw OCR output

    @Builder.Default
    private LocalDateTime processedAt = LocalDateTime.now();
}
