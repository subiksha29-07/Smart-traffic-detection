package com.smarttraffic.backend.dto;

import lombok.*;

@Data @AllArgsConstructor @NoArgsConstructor @Builder
public class AuthResponse {
    private String token;
    private String role;
    private String name;
    private String id;
    private boolean otpRequired;
    private String message;
    private String stationId;
    private String jurisdiction;
}
