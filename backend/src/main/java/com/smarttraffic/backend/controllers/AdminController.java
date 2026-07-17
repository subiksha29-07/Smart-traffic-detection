package com.smarttraffic.backend.controllers;

import com.smarttraffic.backend.dto.ApiResponse;
import com.smarttraffic.backend.models.mysql.Officer;
import com.smarttraffic.backend.models.mysql.PoliceStation;
import com.smarttraffic.backend.security.JwtUtil;
import com.smarttraffic.backend.services.AdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping({"/api/admin", "/admin"})
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final AdminService adminService;
    private final JwtUtil jwtUtil;

    private String getAdminId(String authHeader) {
        String token = authHeader.replace("Bearer ", "");
        Object customId = jwtUtil.extractClaims(token).get("customId");
        return customId == null ? jwtUtil.extractSubject(token) : customId.toString();
    }

    // ── STATIONS ──────────────────────────────────────────────
    @PostMapping("/stations")
    public ResponseEntity<?> addStation(@RequestBody PoliceStation station) {
        return ResponseEntity.ok(ApiResponse.ok("Station saved", adminService.saveStation(station)));
    }

    @GetMapping("/stations")
    public ResponseEntity<?> getAllStations() {
        return ResponseEntity.ok(ApiResponse.ok("Stations fetched", adminService.getAllStations()));
    }

    @GetMapping("/stations/{stationId}/police")
    public ResponseEntity<?> getOfficersByStationId(@PathVariable String stationId) {
        return ResponseEntity.ok(ApiResponse.ok("Officers fetched", adminService.getOfficersByStation(stationId)));
    }

    // ── OFFICERS ──────────────────────────────────────────────
    @PostMapping("/officers")
    public ResponseEntity<?> addOfficer(@RequestBody Officer officer) {
        return ResponseEntity.ok(ApiResponse.ok("Officer saved", adminService.saveOfficer(officer)));
    }

    @GetMapping("/officers/{stationId}")
    public ResponseEntity<?> getOfficersByStation(@PathVariable String stationId) {
        List<Officer> officers = adminService.getOfficersByStation(stationId);
        return ResponseEntity.ok(ApiResponse.ok("Officers fetched", officers));
    }

    // ── DASHBOARD ─────────────────────────────────────────────
    @GetMapping("/dashboard")
    public ResponseEntity<?> getDashboard() {
        return ResponseEntity.ok(ApiResponse.ok("Dashboard data", adminService.getDashboard()));
    }

    @GetMapping("/camera-ops")
    public ResponseEntity<?> getCameraOperations() {
        return ResponseEntity.ok(ApiResponse.ok("Camera operations", adminService.getCameraOperations()));
    }

    @PatchMapping("/camera-evidence/{evidenceId}/review")
    public ResponseEntity<?> reviewEvidence(@PathVariable String evidenceId,
                                            @RequestBody Map<String, String> body,
                                            @RequestHeader("Authorization") String auth) {
        String status = body.getOrDefault("status", "PENDING").toUpperCase();
        String note = body.getOrDefault("note", "");
        return ResponseEntity.ok(ApiResponse.ok("Evidence review updated",
                adminService.reviewEvidence(evidenceId, status, note, getAdminId(auth))));
    }

    // ── USERS ──────────────────────────────────────────────────
    @GetMapping("/users")
    public ResponseEntity<?> getAllUsers() {
        return ResponseEntity.ok(ApiResponse.ok("Users fetched", adminService.getAllUsers()));
    }

    // ── AUDIT LOGS ────────────────────────────────────────────
    @GetMapping("/audit-logs")
    public ResponseEntity<?> getAuditLogs() {
        return ResponseEntity.ok(ApiResponse.ok("Audit logs", adminService.getAuditLogs()));
    }
}
