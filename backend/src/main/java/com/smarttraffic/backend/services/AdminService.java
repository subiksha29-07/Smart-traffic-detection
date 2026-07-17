package com.smarttraffic.backend.services;

import com.smarttraffic.backend.models.mongodb.ActivityLog;
import com.smarttraffic.backend.models.mongodb.Evidence;
import com.smarttraffic.backend.models.mysql.*;
import com.smarttraffic.backend.repositories.mongodb.ActivityLogRepository;
import com.smarttraffic.backend.repositories.mongodb.EvidenceRepository;
import com.smarttraffic.backend.repositories.mysql.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AdminService {

    private final PoliceStationRepository stationRepo;
    private final OfficerRepository officerRepo;
    private final ViolationRepository violationRepo;
    private final UserRepository userRepo;
    private final ActivityLogRepository logRepo;
    private final EvidenceRepository evidenceRepo;
    private final EmailNotificationService emailNotificationService;

    @Value("${app.frontend.url:http://localhost:3000}")
    private String frontendUrl;

    // ── STATIONS ──────────────────────────────────────────────
    public PoliceStation saveStation(PoliceStation station) {
        return stationRepo.save(station);
    }

    public List<PoliceStation> getAllStations() {
        return stationRepo.findAll();
    }

    // ── OFFICERS ──────────────────────────────────────────────
    public Officer saveOfficer(Officer officer) {
        // No password — officers authenticate via email OTP only
        return officerRepo.save(officer);
    }

    public List<Officer> getOfficersByStation(String stationId) {
        return officerRepo.findByStationId(stationId);
    }

    // ── DASHBOARD ─────────────────────────────────────────────
    public Map<String, Object> getDashboard() {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("totalUsers", userRepo.count());
        d.put("totalViolations", violationRepo.count());
        d.put("pendingViolations", violationRepo.countByPaymentStatus(Violation.PaymentStatus.PENDING));
        d.put("paidViolations", violationRepo.countByPaymentStatus(Violation.PaymentStatus.PAID));
        d.put("notPaidViolations", violationRepo.countByPaymentStatus(Violation.PaymentStatus.NOT_PAID));
        d.put("totalStations", stationRepo.count());
        d.put("totalOfficers", officerRepo.count());
        d.put("cameraEvidence", evidenceRepo.count());
        d.put("verifiedEvidence", evidenceRepo.countByAiStatus("VERIFIED"));
        d.put("reviewEvidence", evidenceRepo.countByAiStatus("NEEDS_REVIEW"));

        // Violations by type
        Map<String, Long> byType = new LinkedHashMap<>();
        for (Object[] r : violationRepo.countByViolationType()) byType.put((String) r[0], (Long) r[1]);
        d.put("violationsByType", byType);

        // Peak hours
        Map<Integer, Long> byHour = new LinkedHashMap<>();
        for (Object[] r : violationRepo.countByHour()) byHour.put((Integer) r[0], (Long) r[1]);
        d.put("peakHours", byHour);

        long total = violationRepo.count();
        long paid = violationRepo.countByPaymentStatus(Violation.PaymentStatus.PAID);
        d.put("recoveryRate", total > 0 ? String.format("%.1f%%", (paid * 100.0 / total)) : "0%");

        return d;
    }

    public Map<String, Object> getCameraOperations() {
        Map<String, Object> d = new LinkedHashMap<>();
        long totalEvidence = evidenceRepo.count();
        long verifiedEvidence = evidenceRepo.countByAiStatus("VERIFIED");
        long reviewEvidence = evidenceRepo.countByAiStatus("NEEDS_REVIEW");
        long approvedEvidence = evidenceRepo.countByReviewStatus("APPROVED");
        long rejectedEvidence = evidenceRepo.countByReviewStatus("REJECTED");
        long pendingHumanReview = Math.max(0, totalEvidence - approvedEvidence - rejectedEvidence);
        d.put("totalEvidence", totalEvidence);
        d.put("verifiedEvidence", verifiedEvidence);
        d.put("reviewEvidence", reviewEvidence);
        d.put("approvedEvidence", approvedEvidence);
        d.put("rejectedEvidence", rejectedEvidence);
        d.put("pendingHumanReview", pendingHumanReview);
        d.put("verifiedRate", totalEvidence > 0 ? String.format("%.1f%%", verifiedEvidence * 100.0 / totalEvidence) : "0%");
        d.put("recentEvidence", evidenceRepo.findTop30ByOrderByCapturedAtDesc());

        Map<String, Long> evidenceByStatus = new LinkedHashMap<>();
        evidenceByStatus.put("VERIFIED", verifiedEvidence);
        evidenceByStatus.put("NEEDS_REVIEW", reviewEvidence);
        d.put("evidenceByStatus", evidenceByStatus);

        Map<String, Long> evidenceByVehicle = new LinkedHashMap<>();
        for (Evidence evidence : evidenceRepo.findTop30ByOrderByCapturedAtDesc()) {
            evidenceByVehicle.merge(evidence.getVehicleNumber(), 1L, Long::sum);
        }
        d.put("recentVehicleHits", evidenceByVehicle);
        return d;
    }

    public Evidence reviewEvidence(String evidenceId, String status, String note, String reviewer) {
        if (!List.of("APPROVED", "REJECTED", "PENDING").contains(status)) {
            throw new RuntimeException("Invalid review status");
        }
        Evidence evidence = evidenceRepo.findById(evidenceId)
                .orElseThrow(() -> new RuntimeException("Evidence not found"));

        // Only allow manual review for PENDING evidence (not AUTO_APPROVED ones)
        if ("AUTO_APPROVED".equals(evidence.getReviewStatus())) {
            throw new RuntimeException("This evidence was already auto-approved (confidence ≥ 40%). No manual review needed.");
        }

        evidence.setReviewStatus(status);
        evidence.setReviewNote(note);
        evidence.setReviewedBy(reviewer);
        evidence.setReviewedAt(LocalDateTime.now());
        evidence = evidenceRepo.save(evidence);

        // If admin approves a low-confidence violation, now send the fine to the citizen
        if ("APPROVED".equals(status) && evidence.getViolationId() != null) {
            try {
                Long violationId = Long.parseLong(evidence.getViolationId());
                violationRepo.findById(violationId).ifPresent(violation -> {
                    if (violation.getOwnerEmail() != null && !violation.getOwnerEmail().isBlank()) {
                        String baseUrl = frontendUrl.replaceAll("/+$", "");
                        String paymentUrl = baseUrl + "/citizen/vehicles/" + violation.getVehicleNumber();
                        emailNotificationService.sendViolationPaymentEmail(
                                violation.getOwnerEmail(),
                                violation.getOwnerName(),
                                violation.getVehicleNumber(),
                                violation.getViolationType(),
                                violation.getFineAmount(),
                                violation.getRecommendation(),
                                paymentUrl,
                                violation.getDueDate()
                        );
                    }
                });
            } catch (NumberFormatException ignored) { }
        }

        logRepo.save(ActivityLog.builder()
                .action("EVIDENCE_" + status)
                .actorId(reviewer)
                .actorRole("ADMIN")
                .targetEntity("evidence")
                .targetId(evidenceId)
                .details(Map.of(
                        "vehicleNumber", evidence.getVehicleNumber(),
                        "aiStatus", evidence.getAiStatus(),
                        "note", note == null ? "" : note
                ))
                .build());
        return evidence;
    }

    // ── USERS ─────────────────────────────────────────────────
    public List<Map<String, Object>> getAllUsers() {
        return userRepo.findAll().stream().map(u -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id",         u.getId());
            m.put("name",       u.getName());
            m.put("email",      u.getEmail());
            m.put("phone",      u.getPhone());
            m.put("aadhaar",    u.getAadhaar() != null ? "XXXX-XXXX-" + u.getAadhaar().substring(8) : null);
            m.put("isVerified", u.isVerified());
            return m;
        }).toList();
    }

    // ── AUDIT LOGS ────────────────────────────────────────────
    public List<ActivityLog> getAuditLogs() {
        return logRepo.findTop100ByOrderByTimestampDesc();
    }
}
