package com.smarttraffic.backend.models.mongodb;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import java.time.LocalDateTime;
import java.util.Map;

@Document(collection = "logs")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class ActivityLog {

    @Id
    private String id;

    private String action;        // LOGIN, VIOLATION_CREATED, COMPLAINT_UPDATED, etc.
    private String actorId;       // userId or officerId
    private String actorRole;     // CITIZEN, POLICE, ADMIN
    private String targetEntity;  // violations, complaints, etc.
    private String targetId;
    private Map<String, Object> details;
    private String ipAddress;
    @Builder.Default
    private LocalDateTime timestamp = LocalDateTime.now();
}
