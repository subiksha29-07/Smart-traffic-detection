package com.smarttraffic.backend.services;

import com.smarttraffic.backend.dto.ApiResponse;
import com.smarttraffic.backend.dto.ViolationRequest;
import com.smarttraffic.backend.models.mongodb.Evidence;
import com.smarttraffic.backend.models.mysql.UnpaidFine;
import com.smarttraffic.backend.models.mysql.Vehicle;
import com.smarttraffic.backend.models.mysql.User;
import com.smarttraffic.backend.models.mysql.Violation;
import com.smarttraffic.backend.repositories.mysql.FineRepository;
import com.smarttraffic.backend.repositories.mysql.UnpaidFineRepository;
import com.smarttraffic.backend.repositories.mysql.VehicleRepository;
import com.smarttraffic.backend.repositories.mysql.UserRepository;
import com.smarttraffic.backend.repositories.mysql.ViolationRepository;
import com.smarttraffic.backend.repositories.mongodb.EvidenceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.beans.factory.annotation.Value;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class ViolationService {

    private static final Pattern INDIAN_PLATE = Pattern.compile("^[A-Z]{2}\\d{2}[A-Z]{1,3}\\d{4}$");
    private static final String PENDING_IDENTIFICATION = "PENDING_IDENTIFICATION";

    private final ViolationRepository violationRepo;
    private final VehicleRepository vehicleRepo;
    private final UserRepository userRepo;
    private final UnpaidFineRepository unpaidFineRepo;
    private final FineRepository fineRepo;
    private final EvidenceRepository evidenceRepo;
    private final AiService aiService;
    private final GeminiService geminiService;
    private final LogService logService;
    private final EmailNotificationService emailNotificationService;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    public ApiResponse<Violation> createViolation(ViolationRequest req, String officerId, String stationId) {
        String normalisedPlate = normalisePlate(req.getVehicleNumber());
        if (hasDailyDuplicate(normalisedPlate, req.getViolationType())) {
            return ApiResponse.error("Daily limit reached: this vehicle already has this violation type today.");
        }

        Vehicle vehicle = findVehicleByNormalisedPlate(normalisedPlate);
        int previousViolationCount = (int) violationRepo.countByVehicleNumberAndViolationType(normalisedPlate, req.getViolationType());

        Violation violation = Violation.builder()
                .vehicleNumber(normalisedPlate)
                .ownerName(vehicle != null ? vehicle.getOwnerName() : null)
                .ownerEmail(vehicle != null ? vehicle.getOwnerEmail() : null)
                .ownerContact(vehicle != null ? vehicle.getOwnerContact() : null)
                .violationType(req.getViolationType())
                .fineAmount(req.getFineAmount())
                .location(req.getLocation())
                .paymentStatus(Violation.PaymentStatus.PENDING)
                .dueDate(LocalDateTime.now().plusDays(7))
                .build();

        violation = violationRepo.save(violation);
        attachRecommendation(violation, previousViolationCount);

        if (req.getImageBase64() != null && !req.getImageBase64().isBlank()) {
            Evidence evidence = aiService.verifyImage(
                    req.getImageBase64(), req.getVehicleNumber(), violation.getId().toString());
            violation.setEvidenceId(evidence.getId());
            violationRepo.save(violation);
        }

        notifyOwner(violation);

        logService.log("VIOLATION_CREATED", officerId, "POLICE", "violations", violation.getId().toString(),
                Map.of("vehicleNumber", req.getVehicleNumber(),
                        "type", req.getViolationType(),
                        "dueDate", violation.getDueDate().toString()));

        return ApiResponse.ok("Violation recorded. Due date: " + violation.getDueDate().toLocalDate(), violation);
    }

    public ApiResponse<Violation> createCameraViolation(MultipartFile image,
                                                         String violationType,
                                                         String vehicleNumber,
                                                         String location) throws IOException {
        BigDecimal fineAmount = fineRepo.findByViolationType(violationType)
                .orElseThrow(() -> new RuntimeException("Fine not configured for violation type: " + violationType))
                .getAmount();

        String normalisedPlate = vehicleNumber != null
                && PENDING_IDENTIFICATION.equalsIgnoreCase(vehicleNumber.trim())
                ? PENDING_IDENTIFICATION : normalisePlate(vehicleNumber);
        if (!PENDING_IDENTIFICATION.equals(normalisedPlate)) {
            normalisedPlate = resolveKnownVehicleNumber(normalisedPlate);
        }
        boolean plateIsReadable = INDIAN_PLATE.matcher(normalisedPlate).matches();
        if (!plateIsReadable && !PENDING_IDENTIFICATION.equals(normalisedPlate)) {
            return ApiResponse.error("A clear, valid vehicle number is required before a camera violation can be recorded.");
        }

        String cameraLocation = location == null || location.isBlank()
                ? "Camera location not set" : location.trim();
        if (plateIsReadable && hasDailyDuplicate(normalisedPlate, violationType)) {
            return ApiResponse.error("Daily limit reached: this vehicle already has this violation type today.");
        }
        // An unreadable plate has no vehicle identity, so retain a short
        // debounce only until the event can be identified by OCR.
        if (!plateIsReadable && !violationRepo.findRecentCameraDuplicates(normalisedPlate, violationType,
                cameraLocation, LocalDateTime.now().minusMinutes(2)).isEmpty()) {
            return ApiResponse.error("Duplicate pending camera violation skipped.");
        }

        LocalDateTime recentAfter = LocalDateTime.now().minusMinutes(2);
        Vehicle vehicle = plateIsReadable ? findVehicleByNormalisedPlate(normalisedPlate) : null;
        int previousViolationCount = plateIsReadable
                ? (int) violationRepo.countByVehicleNumberAndViolationType(normalisedPlate, violationType)
                : 0;

        // A no-plate event is saved once for review. When OCR reads a plate a
        // moment later, enrich that same event instead of adding another row.
        if (plateIsReadable) {
            List<Violation> pending = violationRepo.findRecentPendingCameraViolations(
                    violationType, cameraLocation, recentAfter);
            if (!pending.isEmpty()) {
                Violation violation = pending.get(0);
                violation.setVehicleNumber(normalisedPlate);
                violation.setOwnerName(vehicle != null ? vehicle.getOwnerName() : null);
                violation.setOwnerEmail(vehicle != null ? vehicle.getOwnerEmail() : null);
                violation.setOwnerContact(vehicle != null ? vehicle.getOwnerContact() : null);
                violationRepo.save(violation);
                attachRecommendation(violation, previousViolationCount);
                notifyOwner(violation);
                return ApiResponse.ok("Pending camera violation identified from RTO records", violation);
            }
        }

        String imageBase64 = Base64.getEncoder().encodeToString(image.getBytes());
        Violation violation = Violation.builder()
                .vehicleNumber(normalisedPlate)
                .ownerName(vehicle != null ? vehicle.getOwnerName() : null)
                .ownerEmail(vehicle != null ? vehicle.getOwnerEmail() : null)
                .ownerContact(vehicle != null ? vehicle.getOwnerContact() : null)
                .violationType(violationType)
                .fineAmount(fineAmount)
                .location(cameraLocation)
                // PENDING keeps the fine visible and payable in the citizen portal.
                .paymentStatus(Violation.PaymentStatus.PENDING)
                .dueDate(LocalDateTime.now().plusDays(7))
                .build();
        violation = violationRepo.save(violation);
        attachRecommendation(violation, previousViolationCount);

        // Run the captured frame through the same OCR pipeline used for AI
        // violations. The old path saved evidence directly, leaving
        // detectedPlate empty and causing the citizen UI to show "Not detected".
        Evidence evidence = aiService.verifyImage(imageBase64, normalisedPlate, violation.getId().toString());
        violation.setEvidenceId(evidence.getId());
        violationRepo.save(violation);

        notifyOwner(violation);

        logService.log("AI_CAMERA_VIOLATION_CREATED", "AI_CAMERA", "SYSTEM", "violations",
                violation.getId().toString(),
                Map.of("vehicleNumber", normalisedPlate, "type", violationType, "fine", fineAmount.toString()));

        return ApiResponse.ok("AI camera violation recorded", violation);
    }

    private void notifyOwner(Violation violation) {
        if (violation.getOwnerEmail() == null || violation.getOwnerEmail().isBlank()) return;
        String baseUrl = frontendUrl.replaceAll("/+$", "");
        String paymentUrl = baseUrl + "/citizen/vehicles/" + violation.getVehicleNumber();
        emailNotificationService.sendViolationPaymentEmail(
                violation.getOwnerEmail(), violation.getOwnerName(), violation.getVehicleNumber(),
                violation.getViolationType(), violation.getFineAmount(), violation.getRecommendation(),
                paymentUrl, violation.getDueDate());
        userRepo.findByEmail(violation.getOwnerEmail()).ifPresent(owner ->
                logService.log("VIOLATION_NOTIFICATION", owner.getId().toString(), "CITIZEN",
                        "violations", violation.getId().toString(), Map.of(
                                "message", "A new traffic violation requires payment",
                                "vehicleNumber", violation.getVehicleNumber(),
                                "violationType", violation.getViolationType(),
                                "paymentUrl", paymentUrl)));
    }

    private String normalisePlate(String vehicleNumber) {
        return vehicleNumber == null ? "" : vehicleNumber.trim().toUpperCase()
                .replaceAll("[^A-Z0-9]", "");
    }

    /** The fake-RTO data may contain display separators; compare canonical values. */
    private Vehicle findVehicleByNormalisedPlate(String plate) {
        return vehicleRepo.findByVehicleNumber(plate)
                .orElseGet(() -> vehicleRepo.findAll().stream()
                        .filter(v -> plate.equals(normalisePlate(v.getVehicleNumber())))
                        .findFirst()
                        .orElse(null));
    }

    /**
     * Correct a close OCR result only when it has one unambiguous registered
     * vehicle match. This covers lost middle letters and character confusions
     * (for example IN05C0567 → TN05CD5678) without guessing between vehicles.
     */
    private String resolveKnownVehicleNumber(String ocrPlate) {
        String candidate = normalisePlate(ocrPlate);
        if (vehicleRepo.findByVehicleNumber(candidate).isPresent()) return candidate;

        Vehicle best = null;
        int bestDistance = Integer.MAX_VALUE;
        boolean ambiguous = false;
        for (Vehicle vehicle : vehicleRepo.findAll()) {
            String registered = normalisePlate(vehicle.getVehicleNumber());
            int distance = levenshtein(candidate, registered);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = vehicle;
                ambiguous = false;
            } else if (distance == bestDistance) {
                ambiguous = true;
            }
        }
        return best != null && bestDistance <= 3 && !ambiguous
                ? normalisePlate(best.getVehicleNumber()) : candidate;
    }

    private int levenshtein(String left, String right) {
        int[] previous = new int[right.length() + 1];
        for (int j = 0; j <= right.length(); j++) previous[j] = j;
        for (int i = 1; i <= left.length(); i++) {
            int[] current = new int[right.length() + 1];
            current[0] = i;
            for (int j = 1; j <= right.length(); j++) {
                int cost = left.charAt(i - 1) == right.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            previous = current;
        }
        return previous[right.length()];
    }

    private boolean hasDailyDuplicate(String vehicleNumber, String violationType) {
        if (vehicleNumber == null || vehicleNumber.isBlank()) return false;
        LocalDate today = LocalDate.now();
        return !violationRepo.findDailyDuplicates(vehicleNumber, violationType,
                today.atStartOfDay(), today.plusDays(1).atStartOfDay()).isEmpty();
    }

    public List<Violation> getByVehicle(String vehicleNumber) {
        return violationRepo.findByVehicleNumber(vehicleNumber);
    }

    /**
     * Returns violations only if the requesting citizen owns the vehicle.
     * Ownership is checked exclusively against the vehicles table ownerEmail.
     * Falls back to allowing access if the vehicle has no registered owner (ownerEmail null).
     */
    public ApiResponse<List<Violation>> getByVehicleForOwner(String vehicleNumber, String ownerEmail) {
        // Normalize — strip dashes/spaces so TN05CD5678 and TN-05-CD-5678 both work
        String normalized = vehicleNumber.trim().toUpperCase()
                .replace("-", "").replace(" ", "");

        // Try exact match first, then normalized
        Vehicle vehicle = vehicleRepo.findByVehicleNumber(vehicleNumber)
                .or(() -> vehicleRepo.findByVehicleNumber(normalized))
                .orElse(null);

        if (vehicle != null && vehicle.getOwnerEmail() != null
                && !vehicle.getOwnerEmail().isBlank()
                && !ownerEmail.equalsIgnoreCase(vehicle.getOwnerEmail())) {
            return ApiResponse.error("You do not have access to violations for this vehicle");
        }

        // Fetch with both the original and normalized plate
        List<Violation> violations = violationRepo.findByVehicleNumber(vehicleNumber);
        if (violations.isEmpty()) {
            violations = violationRepo.findByVehicleNumber(normalized);
        }
        violations.forEach(violation -> attachRecommendation(violation,
                Math.max(0, (int) violationRepo.countByVehicleNumberAndViolationType(
                        violation.getVehicleNumber(), violation.getViolationType()) - 1)));
        return ApiResponse.ok("Violations fetched", violations);
    }

    public List<UnpaidFine> getUnpaidByStation(String stationId) {
        if (stationId == null || stationId.isBlank()) {
            return List.of();
        }
        return unpaidFineRepo.findByStationId(stationId);
    }

    public List<Violation> getAll() {
        return violationRepo.findAll();
    }

    public ApiResponse<List<Evidence>> getEvidenceForCitizen(Long violationId, String ownerEmail) {
        Violation violation = violationRepo.findById(violationId)
                .orElseThrow(() -> new RuntimeException("Violation not found"));
        if (violation.getOwnerEmail() == null || !violation.getOwnerEmail().equalsIgnoreCase(ownerEmail)) {
            return ApiResponse.error("Evidence not available for this account");
        }
        return ApiResponse.ok("Evidence fetched", evidenceRepo.findByViolationId(violationId.toString()));
    }

    public ApiResponse<UnpaidFine> updateUnpaidFineStatus(Long unpaidFineId, UnpaidFine.ActionStatus status,
                                                           String officerNotes, String officerId) {
        UnpaidFine fine = unpaidFineRepo.findById(unpaidFineId)
                .orElseThrow(() -> new RuntimeException("Unpaid fine not found"));
        fine.setStatus(status);
        fine.setOfficerNotes(officerNotes);
        fine = unpaidFineRepo.save(fine);

        logService.log("UNPAID_FINE_STATUS_UPDATED", officerId, "POLICE", "unpaid_fines",
                unpaidFineId.toString(), Map.of("status", status.name()));
        return ApiResponse.ok("Unpaid fine updated", fine);
    }

    @Scheduled(fixedRate = 3_600_000)
    public void movePastDueViolationsToUnpaidFines() {
        List<Violation> pastDue = violationRepo.findOverdue(LocalDateTime.now());
        if (pastDue.isEmpty()) return;

        for (Violation violation : pastDue) {
            violation.setPaymentStatus(Violation.PaymentStatus.NOT_PAID);
            violationRepo.save(violation);
            archiveUnpaidFine(violation);
            log.info("[SCHEDULER] Moved NOT_PAID violation {} vehicle {} to unpaid_fines",
                    violation.getId(), violation.getVehicleNumber());
        }
        log.info("[SCHEDULER] Moved {} violations to unpaid_fines", pastDue.size());
    }

    public void archiveUnpaidFine(Violation violation) {
        if (unpaidFineRepo.existsByViolationId(violation.getId())) return;

        UnpaidFine fine = UnpaidFine.builder()
                .violationId(violation.getId())
                .vehicleNumber(violation.getVehicleNumber())
                .ownerName(violation.getOwnerName())
                .ownerEmail(violation.getOwnerEmail())
                .violationType(violation.getViolationType())
                .fineAmount(violation.getFineAmount())
                .location(violation.getLocation())
                .dueDate(violation.getDueDate())
                .violationDate(violation.getViolationDate())
                .movedAt(LocalDateTime.now())
                .build();
        unpaidFineRepo.save(fine);
    }

    // ── AI-generated violation (called from AiController) ────────────────
    private static final double AUTO_APPROVE_CONFIDENCE_THRESHOLD = 0.40;

    public ApiResponse<Violation> createAiViolation(
            String vehicleNumber, String violationType, String description,
            java.math.BigDecimal fineAmount, String location, String stationId,
            String imageBase64) {

        String normalisedPlate = vehicleNumber.trim().toUpperCase()
                .replace("-", "").replace(" ", "");

        // Deduplicate — skip if same violation type for this vehicle today
        if (hasDailyDuplicate(normalisedPlate, violationType)) {
            return ApiResponse.error("Daily limit reached: this vehicle already has this violation type today.");
        }

        Vehicle vehicle = vehicleRepo.findByVehicleNumber(normalisedPlate).orElse(null);
        int previousViolationCount = (int) violationRepo.countByVehicleNumberAndViolationType(normalisedPlate, violationType);

        Violation violation = Violation.builder()
                .vehicleNumber(normalisedPlate)
                .ownerName(vehicle != null ? vehicle.getOwnerName() : null)
                .ownerEmail(vehicle != null ? vehicle.getOwnerEmail() : null)
                .ownerContact(vehicle != null ? vehicle.getOwnerContact() : null)
                .violationType(violationType)
                .fineAmount(fineAmount)
                .location(location)
                .paymentStatus(Violation.PaymentStatus.PENDING)
                .dueDate(LocalDateTime.now().plusDays(7))
                .build();

        violation = violationRepo.save(violation);
        attachRecommendation(violation, previousViolationCount);

        // Store evidence and check confidence score
        double confidenceScore = 0.0;
        if (imageBase64 != null && !imageBase64.isBlank()) {
            Evidence evidence = aiService.verifyImage(
                    imageBase64, normalisedPlate, violation.getId().toString());
            violation.setEvidenceId(evidence.getId());
            violationRepo.save(violation);
            confidenceScore = evidence.getConfidenceScore();

            // Auto-approve evidence if confidence >= 40%
            if (confidenceScore >= AUTO_APPROVE_CONFIDENCE_THRESHOLD) {
                evidence.setReviewStatus("AUTO_APPROVED");
                evidence.setReviewNote("Auto-approved: AI confidence score " +
                        String.format("%.0f%%", confidenceScore * 100) + " ≥ 40%");
                evidence.setReviewedAt(LocalDateTime.now());
                evidence.setReviewedBy("AI_SYSTEM");
                evidenceRepo.save(evidence);

                // Notify owner immediately — confidence is sufficient
                notifyOwner(violation);
                log.info("[AI] Auto-approved violation id={} vehicle={} type={} confidence={}%",
                        violation.getId(), normalisedPlate, violationType,
                        String.format("%.0f", confidenceScore * 100));
            } else {
                // Hold fine — needs admin review
                evidence.setReviewStatus("PENDING");
                evidenceRepo.save(evidence);
                log.info("[AI] Violation HELD for admin review: id={} vehicle={} confidence={}% (below 40%)",
                        violation.getId(), normalisedPlate,
                        String.format("%.0f", confidenceScore * 100));
            }
        } else {
            // No image — notify owner directly (manual/officer entry)
            notifyOwner(violation);
        }

        logService.log("AI_VIOLATION_CREATED", "AI_CAMERA", "SYSTEM", "violations",
                violation.getId().toString(),
                Map.of("vehicle", normalisedPlate, "type", violationType,
                        "confidence", String.format("%.2f", confidenceScore),
                        "autoApproved", String.valueOf(confidenceScore >= AUTO_APPROVE_CONFIDENCE_THRESHOLD)));

        return ApiResponse.ok("AI violation recorded", violation);
    }

    private void attachRecommendation(Violation violation, int previousViolationCount) {
        violation.setRecommendation(geminiService.getViolationRecommendation(
                violation.getViolationType(), violation.getVehicleNumber(), previousViolationCount));
    }
}
