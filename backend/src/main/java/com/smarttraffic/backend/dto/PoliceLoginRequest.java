package com.smarttraffic.backend.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * Police login Step 1 request.
 *
 * All 3 fields are mandatory and must match the DB record exactly:
 *   email      → officers.email
 *   officerId  → officers.officer_id
 *   stationId  → officers.station_id
 *
 * Only if all 3 match → OTP is sent to the officer's email.
 */
@Data
public class PoliceLoginRequest {

    @NotBlank(message = "Email is required")
    private String email;

    @NotBlank(message = "Officer ID is required")
    private String officerId;

    @NotBlank(message = "Station ID is required")
    private String stationId;
}
