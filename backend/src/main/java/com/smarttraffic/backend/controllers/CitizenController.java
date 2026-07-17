package com.smarttraffic.backend.controllers;

import com.smarttraffic.backend.dto.ApiResponse;
import com.smarttraffic.backend.security.JwtUtil;
import com.smarttraffic.backend.services.PaymentService;
import com.smarttraffic.backend.services.LogService;
import com.smarttraffic.backend.services.VehicleService;
import com.smarttraffic.backend.services.ViolationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;


@RestController
@RequestMapping({"/api/citizen", "/citizen"})
@RequiredArgsConstructor
@PreAuthorize("hasRole('CITIZEN')")
public class CitizenController {

    private final VehicleService   vehicleService;
    private final ViolationService violationService;
    private final PaymentService   paymentService;
    private final JwtUtil          jwtUtil;
    private final LogService       logService;

    private Long getUserId(String authHeader) {
        String token = authHeader.replace("Bearer ", "");
        return Long.parseLong((String) jwtUtil.extractClaims(token).get("id"));
    }

    private String getUserEmail(String authHeader) {
        String token = authHeader.replace("Bearer ", "");
        return jwtUtil.extractSubject(token);
    }

    // -- VEHICLES ---------------------------------------------------------

    @GetMapping("/notifications")
    public ResponseEntity<?> getNotifications(@RequestHeader("Authorization") String auth) {
        return ResponseEntity.ok(ApiResponse.ok("Notifications fetched",
                logService.getNotificationsForCitizen(getUserId(auth).toString())));
    }

    @PostMapping("/notifications/read")
    public ResponseEntity<?> markNotificationsRead(@RequestHeader("Authorization") String auth) {
        logService.markViolationNotificationsRead(getUserId(auth).toString());
        return ResponseEntity.ok(ApiResponse.ok("Notifications marked as read", null));
    }

    @GetMapping("/vehicles")
    public ResponseEntity<?> getMyVehicles(@RequestHeader("Authorization") String auth) {
        return ResponseEntity.ok(
                ApiResponse.ok("Vehicles fetched",
                        vehicleService.getVehiclesByOwnerEmail(getUserEmail(auth))));
    }

    @GetMapping("/vehicles/{vehicleNumber}")
    public ResponseEntity<?> getVehicle(@PathVariable String vehicleNumber,
                                        @RequestHeader("Authorization") String auth) {
        return ResponseEntity.ok(
                vehicleService.getOwnedVehicle(vehicleNumber, getUserEmail(auth)));
    }

    // -- VIOLATIONS -------------------------------------------------------

    @GetMapping("/violations/{vehicleNumber}")
    public ResponseEntity<?> getViolations(@PathVariable String vehicleNumber,
                                           @RequestHeader("Authorization") String auth) {
        return ResponseEntity.ok(
                violationService.getByVehicleForOwner(vehicleNumber, getUserEmail(auth)));
    }

    @GetMapping("/violations/id/{violationId}/evidence")
    public ResponseEntity<?> getViolationEvidence(@PathVariable Long violationId,
                                                  @RequestHeader("Authorization") String auth) {
        return ResponseEntity.ok(
                violationService.getEvidenceForCitizen(violationId, getUserEmail(auth)));
    }

    // -- PAYMENTS ---------------------------------------------------------

    @PostMapping("/violations/{violationId}/pay")
    public ResponseEntity<?> payFine(@PathVariable Long violationId,
                                     @RequestBody Map<String, String> body,
                                     @RequestHeader("Authorization") String auth) {
        return ResponseEntity.ok(
                paymentService.payFine(violationId, body.get("method"), getUserId(auth)));
    }

    @GetMapping("/missing-vehicles")
    public ResponseEntity<?> getMyMissingVehicles(@RequestHeader("Authorization") String auth) {
        return ResponseEntity.ok(ApiResponse.ok("Missing vehicle cases", vehicleService.getMissingVehiclesForOwner(getUserEmail(auth))));
    }

    @PostMapping("/missing-vehicles/{id}/collection-code")
    public ResponseEntity<?> collectionCode(@PathVariable Long id, @RequestHeader("Authorization") String auth) {
        return ResponseEntity.ok(vehicleService.generateCollectionCode(id, getUserEmail(auth)));
    }

    @PostMapping("/missing-vehicles/{id}/collection-code/cancel")
    public ResponseEntity<?> cancelCollectionCode(@PathVariable Long id, @RequestHeader("Authorization") String auth) {
        return ResponseEntity.ok(vehicleService.cancelCollectionCode(id, getUserEmail(auth)));
    }
}
