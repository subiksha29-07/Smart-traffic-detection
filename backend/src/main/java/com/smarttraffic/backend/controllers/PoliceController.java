package com.smarttraffic.backend.controllers;

import com.smarttraffic.backend.dto.ApiResponse;
import com.smarttraffic.backend.dto.ViolationRequest;
import com.smarttraffic.backend.models.mysql.MissingVehicle;
import com.smarttraffic.backend.models.mysql.Officer;
import com.smarttraffic.backend.models.mysql.PoliceStation;
import com.smarttraffic.backend.models.mysql.UnpaidFine;
import com.smarttraffic.backend.repositories.mysql.OfficerRepository;
import com.smarttraffic.backend.repositories.mysql.PoliceStationRepository;
import com.smarttraffic.backend.repositories.mysql.MissingVehicleRepository;
import com.smarttraffic.backend.security.JwtUtil;
import com.smarttraffic.backend.services.VehicleService;
import com.smarttraffic.backend.services.ViolationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping({"/api/police", "/police"})
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('OFFICER','POLICE')")
public class PoliceController {

    private final ViolationService violationService;
    private final VehicleService   vehicleService;
    private final JwtUtil          jwtUtil;
    private final OfficerRepository officerRepo;
    private final PoliceStationRepository stationRepo;
    private final MissingVehicleRepository missingVehicleRepo;

    private String getOfficerId(String auth) {
        return (String) jwtUtil.extractClaims(auth.replace("Bearer ", "")).get("officerId");
    }

    private String getStationId(String auth) {
        return (String) jwtUtil.extractClaims(auth.replace("Bearer ", "")).get("stationId");
    }

    // -- VIOLATIONS -------------------------------------------------------

    @PostMapping("/violation")
    public ResponseEntity<?> createViolation(@Valid @RequestBody ViolationRequest req,
                                             @RequestHeader("Authorization") String auth) {
        return ResponseEntity.ok(
                violationService.createViolation(req, getOfficerId(auth), getStationId(auth)));
    }

    @GetMapping("/violations")
    public ResponseEntity<?> getStationUnpaidViolations(@RequestHeader("Authorization") String auth) {
        return ResponseEntity.ok(ApiResponse.ok("Unpaid fines",
                violationService.getUnpaidByStation(getStationId(auth))));
    }

    @PatchMapping("/unpaid-fines/{id}/status")
    public ResponseEntity<?> updateUnpaidFineStatus(@PathVariable Long id,
                                                     @RequestBody Map<String, String> body,
                                                     @RequestHeader("Authorization") String auth) {
        UnpaidFine.ActionStatus status = UnpaidFine.ActionStatus.valueOf(body.get("status"));
        return ResponseEntity.ok(violationService.updateUnpaidFineStatus(
                id, status, body.get("notes"), getOfficerId(auth)));
    }

    // -- MISSING VEHICLES -------------------------------------------------

    @PostMapping("/missing")
    public ResponseEntity<?> reportMissingVehicle(@RequestBody Map<String, String> body,
                                                   @RequestHeader("Authorization") String auth) {
        return ResponseEntity.ok(vehicleService.reportMissingByPolice(
                body.get("vehicleNumber"), getOfficerId(auth), getStationId(auth)));
    }

    @GetMapping("/missing-vehicles")
    public ResponseEntity<?> getMissingVehicles() {
        // Watchlist = only active (unsolved) cases — exclude CLOSED
        List<MissingVehicle> active = missingVehicleRepo.findByStatusNot(MissingVehicle.MissingStatus.CLOSED);

        List<Map<String, Object>> enriched = active.stream().map(v -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", v.getId());
            m.put("vehicleNumber", v.getVehicleNumber());
            m.put("vehicleType", v.getVehicleType());
            m.put("ownerName", v.getOwnerName());
            m.put("ownerContact", v.getOwnerContact());
            m.put("ownerEmail", v.getOwnerEmail());
            m.put("status", v.getStatus());
            m.put("reportedAt", v.getReportedAt());
            m.put("officerNotes", v.getOfficerNotes());

            // Reported station info
            m.put("reportedByOfficerId", v.getReportedBy());
            m.put("reportedStationId", v.getStationId());
            String reportedStationName = stationRepo.findByStationId(v.getStationId())
                    .map(PoliceStation::getStationName).orElse(v.getStationId());
            m.put("reportedStationName", reportedStationName);

            // Reported officer name
            String officerName = officerRepo.findByOfficerId(v.getReportedBy())
                    .map(Officer::getName).orElse(v.getReportedBy());
            m.put("reportedByOfficerName", officerName);

            // Found station info (if found)
            if (v.getFoundStationId() != null) {
                m.put("foundStationId", v.getFoundStationId());
                String foundStationName = stationRepo.findByStationId(v.getFoundStationId())
                        .map(PoliceStation::getStationName).orElse(v.getFoundStationId());
                m.put("foundStationName", foundStationName);
                m.put("foundByOfficerId", v.getFoundByOfficerId());
                m.put("foundAt", v.getFoundAt());
            }

            // Undo window
            if (v.getFoundUndoUntil() != null) {
                m.put("foundUndoUntil", v.getFoundUndoUntil());
            }

            return m;
        }).collect(Collectors.toList());

        return ResponseEntity.ok(ApiResponse.ok("Missing vehicles", enriched));
    }

    @PatchMapping("/missing-vehicles/{id}/status")
    public ResponseEntity<?> updateMissingVehicleStatus(@PathVariable Long id,
                                                         @RequestBody Map<String, String> body,
                                                         @RequestHeader("Authorization") String auth) {
        MissingVehicle.MissingStatus status = MissingVehicle.MissingStatus.valueOf(body.get("status"));
        return ResponseEntity.ok(vehicleService.transition(vehicleService.getMissingVehicle(id), status, body.get("notes"), getOfficerId(auth), getStationId(auth)));
    }

    @PostMapping("/missing-vehicles/{id}/undo-found")
    public ResponseEntity<?> undoFound(@PathVariable Long id, @RequestHeader("Authorization") String auth) {
        return ResponseEntity.ok(vehicleService.undoFound(id, getOfficerId(auth), getStationId(auth)));
    }

    @PostMapping("/missing-vehicles/{id}/close")
    public ResponseEntity<?> closeMissingCase(@PathVariable Long id, @RequestBody Map<String, String> body, @RequestHeader("Authorization") String auth) {
        return ResponseEntity.ok(vehicleService.closeWithCode(id, body.get("code"), getOfficerId(auth), getStationId(auth)));
    }
}
