package com.smarttraffic.backend.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * Generic OTP verification payload — used for both citizen login OTP
 * and officer login OTP step-2.
 */
@Data
public class OtpVerifyRequest {

    @NotBlank(message = "Email is required")
    private String email;

    @NotBlank(message = "OTP is required")
    private String otp;
}
