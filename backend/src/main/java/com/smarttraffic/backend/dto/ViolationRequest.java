package com.smarttraffic.backend.dto;

import jakarta.validation.constraints.*;
import lombok.Data;
import java.math.BigDecimal;

@Data
public class ViolationRequest {

    @NotBlank
    @Pattern(regexp = "^[A-Z]{2}-\\d{2}-[A-Z]{2}-\\d{4}$",
             message = "Vehicle number format: TN-00-XX-0000")
    private String vehicleNumber;

    @NotBlank private String violationType;

    @NotNull @DecimalMin("0.0")
    private BigDecimal fineAmount;

    private String location;
    private String imageBase64;
}
