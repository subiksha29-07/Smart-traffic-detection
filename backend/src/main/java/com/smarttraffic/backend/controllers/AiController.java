package com.smarttraffic.backend.controllers;

import com.smarttraffic.backend.dto.ApiResponse;
import com.smarttraffic.backend.models.mysql.MissingVehicle;
import com.smarttraffic.backend.models.mysql.Violation;
import com.smarttraffic.backend.repositories.mysql.MissingVehicleRepository;
import com.smarttraffic.backend.services.AiService;
import com.smarttraffic.backend.services.ViolationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Public endpoints consumed by the Python AI service and the frontend.
 * No authentication required — these are called from within the same
 * private network (AI → Backend → DB).
 *
 * If you deploy publicly, add an API-key check here.
 */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
@Slf4j
public class AiController {

    private final AiService                aiService;
    private final ViolationService         violationService;
    private final MissingVehicleRepository missingVehicleRepo;
    private final com.smarttraffic.backend.services.VehicleService vehicleService;

    // ── Missing vehicle lookup ──────────────────────────────────────────
    /**
     * Called by Python AI service after plate extraction.
     * GET /api/ai/missing-check?plate=MH12AB1234
     */
    @GetMapping("/missing-check")
    public ResponseEntity<?> missingCheck(@RequestParam String plate) {
        if (plate == null || plate.isBlank()) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("plate parameter is required"));
        }

        String normalised = plate.trim().toUpperCase().replace("-", "").replace(" ", "");
        log.debug("[AI] Missing vehicle check for plate={}", normalised);

        var record = missingVehicleRepo
                .findByVehicleNumberAndStatusNot(normalised, MissingVehicle.MissingStatus.CLOSED)
                .orElse(null);

        if (record != null) {
            log.info("[AI] 🚨 MISSING VEHICLE detected: plate={} status={}", normalised, record.getStatus());
            return ResponseEntity.ok(ApiResponse.ok("Missing vehicle found", Map.of(
                    "isMissing",     true,
                    "vehicleNumber", normalised,
                    "status",        record.getStatus().name(),
                    "ownerName",     record.getOwnerName() != null ? record.getOwnerName() : "",
                    "stationId",     record.getStationId() != null ? record.getStationId() : ""
            )));
        }

        return ResponseEntity.ok(ApiResponse.ok("Vehicle not missing", Map.of(
                "isMissing",     false,
                "vehicleNumber", normalised
        )));
    }

    /** Camera OCR calls this once a readable plate is detected. */
    @PostMapping("/missing-detection")
    public ResponseEntity<?> missingDetection(@RequestBody Map<String, String> body) {
        String plate = body.get("plate");
        if (plate == null || plate.isBlank()) return ResponseEntity.badRequest().body(ApiResponse.error("plate is required"));
        return ResponseEntity.ok(vehicleService.recordDetection(plate, body.getOrDefault("location", "Unknown location"), body.getOrDefault("stationId", "")));
    }

    // ── AI-generated violation ingest ──────────────────────────────────
    /**
     * Called when the AI service detects a violation and wants to auto-create it.
     * POST /api/ai/violation
     * Body (JSON):
     * {
     *   "vehicleNumber": "MH12AB1234",
     *   "violationType": "NO_HELMET",
     *   "fineAmount":    1000.0,
     *   "description":   "Rider without helmet detected",
     *   "location":      "Andheri East, Mumbai",
     *   "stationId":     "STN001",
     *   "confidence":    0.85,
     *   "imageBase64":   "..." (optional)
     * }
     */
    @PostMapping("/violation")
    public ResponseEntity<?> createAiViolation(@RequestBody Map<String, Object> body) {
        String vehicleNumber = (String) body.get("vehicleNumber");
        String violationType = (String) body.getOrDefault("violationType", "UNKNOWN");
        String description   = (String) body.getOrDefault("description", "AI-detected violation");
        String location      = (String) body.getOrDefault("location", "");
        String stationId     = (String) body.getOrDefault("stationId", "");
        String imageBase64   = (String) body.getOrDefault("imageBase64", "");

        if (vehicleNumber == null || vehicleNumber.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("vehicleNumber is required"));
        }

        double fineAmt = body.containsKey("fineAmount")
                ? Double.parseDouble(body.get("fineAmount").toString())
                : 500.0;

        log.info("[AI] Auto-violation: vehicle={} type={} fine={}", vehicleNumber, violationType, fineAmt);

        try {
            var result = violationService.createAiViolation(
                    vehicleNumber, violationType, description,
                    BigDecimal.valueOf(fineAmt), location, stationId, imageBase64);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("[AI] Failed to create violation: {}", e.getMessage());
            return ResponseEntity.badRequest().body(ApiResponse.error(e.getMessage()));
        }
    }

    // Image scan endpoint used by AI integrations.
    /**
     * Full AI scan from base64 image.
     * POST /api/ai/scan
     * Body: { "imageBase64": "...", "checkMissing": true }
     */
    @PostMapping("/scan")
    public ResponseEntity<?> scan(@RequestBody Map<String, Object> body) {
        String imageBase64 = (String) body.get("imageBase64");
        if (imageBase64 == null || imageBase64.isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error("imageBase64 is required"));
        }
        boolean checkMissing = (boolean) body.getOrDefault("checkMissing", true);
        return ResponseEntity.ok(ApiResponse.ok("AI scan complete",
                aiService.fullScan(imageBase64, checkMissing)));
    }
}
