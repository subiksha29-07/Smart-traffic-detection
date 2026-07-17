package com.smarttraffic.backend.controllers;

import com.smarttraffic.backend.dto.ApiResponse;
import com.smarttraffic.backend.services.ViolationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/violations")
@RequiredArgsConstructor
public class ViolationIngestController {

    private final ViolationService violationService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('OFFICER','POLICE','ADMIN')")
    public ResponseEntity<?> createViolation(
            @RequestParam("image") MultipartFile image,
            @RequestParam("violation_type") String violationType,
            @RequestParam("vehicle_number") String vehicleNumber,
            @RequestParam(value = "location", required = false, defaultValue = "AI Camera") String location
    ) throws Exception {
        if (image == null || image.isEmpty()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("image file is required"));
        }
        return ResponseEntity.ok(
                violationService.createCameraViolation(image, violationType, vehicleNumber, location));
    }
}
