package com.smarttraffic.backend.services;

import com.smarttraffic.backend.dto.ApiResponse;
import com.smarttraffic.backend.models.mysql.MissingVehicle;
import com.smarttraffic.backend.models.mysql.Vehicle;
import com.smarttraffic.backend.repositories.mysql.MissingVehicleRepository;
import com.smarttraffic.backend.repositories.mysql.PoliceStationRepository;
import com.smarttraffic.backend.repositories.mysql.VehicleRepository;
import com.smarttraffic.backend.repositories.mysql.OfficerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@Service
@RequiredArgsConstructor
public class VehicleService {

    private final VehicleRepository vehicleRepo;
    private final MissingVehicleRepository missingVehicleRepo;
    private final PoliceStationRepository stationRepo;
    private final FakeApiSyncService fakeApiSyncService;
    private final LogService logService;
    private final OfficerRepository officerRepo;
    private final EmailNotificationService emailService;

    private String stationName(String stationId) {
        if (stationId == null) return "Unknown Station";
        return stationRepo.findByStationId(stationId)
                .map(s -> s.getStationName() != null ? s.getStationName() : stationId)
                .orElse(stationId);
    }

    public ApiResponse<MissingVehicle> reportMissingByPolice(String vehicleNumber, String officerId, String stationId) {
        return reportMissing(vehicleNumber, officerId, MissingVehicle.ReportedByRole.OFFICER, stationId);
    }

    private static String normalisePlate(String vehicleNumber) {
        if (vehicleNumber == null) return "";
        return vehicleNumber.trim().toUpperCase().replaceAll("[^A-Z0-9]", "");
    }

    private ApiResponse<MissingVehicle> reportMissing(String vehicleNumber, String reportedBy,
                                                       MissingVehicle.ReportedByRole role, String stationId) {
        String normalised = normalisePlate(vehicleNumber);

        // RTO data stores plates without display separators (TN05CD5678), while
        // officers normally type them with separators (TN-05-CD-5678).  If the
        // local RTO mirror is stale, refresh it once before reporting a false
        // "Vehicle not found" result.
        Vehicle vehicle = findVehicleByNormalisedPlate(normalised);
        if (vehicle == null) {
            java.io.File rtoDir = fakeApiSyncService.resolveRtoDir();
            if (rtoDir != null) {
                fakeApiSyncService.syncVehicles(new java.io.File(rtoDir, "vehicles.json"));
                vehicle = findVehicleByNormalisedPlate(normalised);
            }
        }
        if (vehicle == null) throw new RuntimeException("Vehicle not found in the RTO records: " + vehicleNumber);

        missingVehicleRepo.findByVehicleNumberAndStatusNot(normalised, MissingVehicle.MissingStatus.CLOSED)
                .ifPresent(existing -> {
                    throw new RuntimeException("An active missing vehicle report already exists for " + normalised);
                });

        MissingVehicle missing = MissingVehicle.builder()
                .vehicleNumber(vehicle.getVehicleNumber())
                .ownerName(vehicle.getOwnerName())
                .ownerEmail(vehicle.getOwnerEmail())
                .ownerContact(vehicle.getOwnerContact())
                .vehicleType(vehicle.getVehicleType())
                .reportedBy(reportedBy)
                .reportedByRole(role)
                .stationId(stationId)
                .status(MissingVehicle.MissingStatus.REPORTED)
                .reportedAt(LocalDateTime.now())
                .build();
        missing = missingVehicleRepo.save(missing);

        // Email owner: reported and under investigation
        if (vehicle.getOwnerEmail() != null && !vehicle.getOwnerEmail().isBlank()) {
            String sName = stationName(stationId);
            emailService.sendMissingVehicleEmail(
                    vehicle.getOwnerEmail(),
                    "Your vehicle " + vehicle.getVehicleNumber() + " has been reported missing",
                    "Dear <b>" + vehicle.getOwnerName() + "</b>,<br><br>" +
                    "Your vehicle <b>" + vehicle.getVehicleNumber() + "</b> has been reported missing and is now <b>under investigation</b> at <b>" + sName + "</b>.<br><br>" +
                    "Our officers are actively working on your case. You will receive an update at every stage.<br><br>" +
                    "If you have any information, please contact <b>" + sName + "</b> directly."
            );
        }

        logService.log("MISSING_VEHICLE_REPORTED", reportedBy, role.name(), "missing_vehicles",
                missing.getId().toString(), Map.of("vehicleNumber", normalised));
        return ApiResponse.ok("Missing vehicle report created", missing);
    }

    private Vehicle findVehicleByNormalisedPlate(String normalised) {
        return vehicleRepo.findByVehicleNumber(normalised)
                .orElseGet(() -> vehicleRepo.findAll().stream()
                        .filter(v -> normalisePlate(v.getVehicleNumber()).equals(normalised))
                        .findFirst()
                        .orElse(null));
    }

    public List<MissingVehicle> getMissingVehicles() {
        return missingVehicleRepo.findAll();
    }

    public MissingVehicle getMissingVehicle(Long id) {
        return missingVehicleRepo.findById(id).orElseThrow(() -> new RuntimeException("Missing vehicle report not found"));
    }
    public List<MissingVehicle> getMissingVehiclesForOwner(String email) { return missingVehicleRepo.findByOwnerEmail(email); }

    public ApiResponse<MissingVehicle> updateMissingVehicleStatus(Long id, MissingVehicle.MissingStatus status,
                                                                   String notes, String officerId) {
        MissingVehicle missing = missingVehicleRepo.findById(id)
                .orElseThrow(() -> new RuntimeException("Missing vehicle report not found"));
        return transition(missing, status, notes, officerId, null);
    }

    public ApiResponse<MissingVehicle> transition(MissingVehicle missing, MissingVehicle.MissingStatus next,
                                                   String notes, String officerId, String officerStation) {
        LocalDateTime now = LocalDateTime.now();
        MissingVehicle.MissingStatus current = missing.getStatus();
        boolean isSameStation = missing.getStationId() != null && missing.getStationId().equals(officerStation);
        boolean isComplaintStation = isSameStation;
        String complaintStationName = stationName(missing.getStationId());
        String foundStationName = stationName(officerStation);

        if (next == MissingVehicle.MissingStatus.FOUND) {
            if (current != MissingVehicle.MissingStatus.REPORTED && current != MissingVehicle.MissingStatus.INVESTIGATING)
                throw new RuntimeException("Vehicle is not available to mark as found");
            missing.setFoundAt(now);
            missing.setFoundByOfficerId(officerId);
            missing.setFoundStationId(officerStation);
            missing.setFoundUndoUntil(now.plusMinutes(10));

            if (isSameStation) {
                // Same station found it — skip TRANSFERRED, go straight to READY_FOR_COLLECTION
                missing.setStatus(MissingVehicle.MissingStatus.READY_FOR_COLLECTION);
                missing.setConfirmedAt(now);
                missing.setConfirmedByOfficerId(officerId);
                missing.setOfficerNotes(notes);
                missing = missingVehicleRepo.save(missing);
                // Email: found + ready for collection at same station
                emailService.sendMissingVehicleEmail(
                        missing.getOwnerEmail(),
                        "Great news! Your vehicle " + missing.getVehicleNumber() + " has been found",
                        "Dear <b>" + missing.getOwnerName() + "</b>,<br><br>" +
                        "Your vehicle <b>" + missing.getVehicleNumber() + "</b> has been found by <b>" + foundStationName + "</b>.<br><br>" +
                        "Since this is the same station that received your complaint, the vehicle is already <b>ready for collection</b>.<br><br>" +
                        "Please visit <b>" + complaintStationName + "</b> to collect your vehicle. A collection code will be sent to you shortly."
                );
                logService.log("MISSING_VEHICLE_FOUND_AND_READY", officerId, "POLICE", "missing_vehicles",
                        missing.getId().toString(), Map.of("station", String.valueOf(officerStation), "sameStation", "true"));
                return ApiResponse.ok("Vehicle found and ready for collection at same station", missing);
            } else {
                // Different station found it — needs transfer
                emailService.sendMissingVehicleEmail(
                        missing.getOwnerEmail(),
                        "Your vehicle " + missing.getVehicleNumber() + " has been found",
                        "Dear <b>" + missing.getOwnerName() + "</b>,<br><br>" +
                        "Your vehicle <b>" + missing.getVehicleNumber() + "</b> has been found by <b>" + foundStationName + "</b>.<br><br>" +
                        "It will be transferred to your complaint station <b>" + complaintStationName + "</b>. " +
                        "You will be notified once it is ready for collection."
                );
            }

        } else if (next == MissingVehicle.MissingStatus.TRANSFERRED) {
            if (current != MissingVehicle.MissingStatus.FOUND ||
                    !officerStation.equals(missing.getFoundStationId()))
                throw new RuntimeException("Only the finding station can mark a vehicle as transferred");
            missing.setTransferredAt(now);
            missing.setTransferredByOfficerId(officerId);
            missing.setTransferFromStationId(officerStation);

        } else if (next == MissingVehicle.MissingStatus.READY_FOR_COLLECTION) {
            if (!isComplaintStation ||
                    !(current == MissingVehicle.MissingStatus.TRANSFERRED ||
                      (current == MissingVehicle.MissingStatus.FOUND && officerStation.equals(missing.getFoundStationId()))))
                throw new RuntimeException("Complaint station must confirm vehicle is present before collection");
            missing.setConfirmedAt(now);
            missing.setConfirmedByOfficerId(officerId);
            // Email: ready for collection
            emailService.sendMissingVehicleEmail(
                    missing.getOwnerEmail(),
                    "Your vehicle " + missing.getVehicleNumber() + " is ready for collection",
                    "Dear <b>" + missing.getOwnerName() + "</b>,<br><br>" +
                    "Your vehicle <b>" + missing.getVehicleNumber() + "</b> is now <b>ready for collection</b> at <b>" + complaintStationName + "</b>.<br><br>" +
                    "Please visit the station with a valid ID. A 6-digit collection code will be generated when you arrive."
            );

        } else if (next == MissingVehicle.MissingStatus.INVESTIGATING) {
            if (!isComplaintStation)
                throw new RuntimeException("Only the complaint station can reactivate this case");
            emailService.sendMissingVehicleEmail(
                    missing.getOwnerEmail(),
                    "Missing vehicle case reactivated — " + missing.getVehicleNumber(),
                    "Dear <b>" + missing.getOwnerName() + "</b>,<br><br>" +
                    "We apologise. Your missing-vehicle case for <b>" + missing.getVehicleNumber() + "</b> has been reactivated and remains under active investigation at <b>" + complaintStationName + "</b>."
            );

        } else if (next == MissingVehicle.MissingStatus.CLOSED) {
            throw new RuntimeException("Use the collection-code close action");
        }

        missing.setStatus(next);
        missing.setOfficerNotes(notes);
        missing = missingVehicleRepo.save(missing);
        logService.log("MISSING_VEHICLE_" + next.name(), officerId, "POLICE", "missing_vehicles",
                missing.getId().toString(),
                Map.of("from", current.name(), "station", String.valueOf(officerStation)));
        return ApiResponse.ok("Missing vehicle updated", missing);
    }

    public ApiResponse<MissingVehicle> undoFound(Long id, String officerId, String stationId) {
        MissingVehicle missing = missingVehicleRepo.findById(id).orElseThrow(() -> new RuntimeException("Missing vehicle report not found"));
        if (missing.getStatus() != MissingVehicle.MissingStatus.FOUND || !officerId.equals(missing.getFoundByOfficerId()) || missing.getFoundUndoUntil() == null || LocalDateTime.now().isAfter(missing.getFoundUndoUntil())) throw new RuntimeException("The 10-minute undo window is unavailable");
        missing.setStatus(MissingVehicle.MissingStatus.REPORTED); missing.setFoundUndoUntil(null); missingVehicleRepo.save(missing);
        emailService.sendMissingVehicleEmail(missing.getOwnerEmail(), "Correction: case still active", "Please ignore the previous notification. The report was made in error. Your case is still active.");
        logService.log("MISSING_VEHICLE_FOUND_UNDONE", officerId, "POLICE", "missing_vehicles", id.toString(), Map.of("station", stationId, "mistake", true));
        return ApiResponse.ok("Found action undone", missing);
    }

    public ApiResponse<Map<String, Object>> recordDetection(String plate, String location, String stationId) {
        String normalized = plate.replaceAll("[^A-Za-z0-9]", "").toUpperCase();
        MissingVehicle missing = missingVehicleRepo.findByVehicleNumberAndStatusIn(normalized, List.of(MissingVehicle.MissingStatus.REPORTED, MissingVehicle.MissingStatus.INVESTIGATING)).orElse(null);
        if (missing == null) return ApiResponse.ok("No active missing case", Map.of("matched", false));
        String when = java.time.format.DateTimeFormatter.ofPattern("hh:mm a").format(LocalDateTime.now());
        emailService.sendMissingVehicleEmail(missing.getOwnerEmail(), "Missing vehicle spotted", "Your vehicle <b>" + normalized + "</b> was spotted at " + location + " at " + when + ". Police have been alerted.");
        officerRepo.findByStationId(stationId).forEach(o -> emailService.sendMissingVehicleEmail(o.getEmail(), "Missing vehicle detected", "Missing vehicle <b>" + normalized + "</b> detected at " + location + ". Complaint registered at " + missing.getStationId() + ". Please intercept and coordinate with " + missing.getStationId() + "."));
        logService.log("MISSING_VEHICLE_SPOTTED", "CAMERA", "SYSTEM", "missing_vehicles", missing.getId().toString(), Map.of("location", location, "cameraStation", stationId));
        return ApiResponse.ok("Missing vehicle alert sent", Map.of("matched", true, "caseId", missing.getId()));
    }

    public ApiResponse<Map<String, Object>> generateCollectionCode(Long id, String ownerEmail) {
        MissingVehicle m = missingVehicleRepo.findById(id).orElseThrow(() -> new RuntimeException("Missing vehicle report not found"));
        if (!ownerEmail.equalsIgnoreCase(m.getOwnerEmail()) || m.getStatus() != MissingVehicle.MissingStatus.READY_FOR_COLLECTION) throw new RuntimeException("Collection code is not available");
        if (m.getCollectionCodeAttempts() >= 3) throw new RuntimeException("Collection attempts exhausted; station admin must verify identity manually");
        String code = String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000)); m.setCollectionCode(code); m.setCollectionCodeExpiresAt(LocalDateTime.now().plusMinutes(30)); m.setCollectionCodeAttempts(m.getCollectionCodeAttempts() + 1); missingVehicleRepo.save(m);
        return ApiResponse.ok("Collection code generated", Map.of("code", code, "expiresAt", m.getCollectionCodeExpiresAt(), "attemptsRemaining", 3 - m.getCollectionCodeAttempts()));
    }

    public ApiResponse<MissingVehicle> cancelCollectionCode(Long id, String ownerEmail) { MissingVehicle m = missingVehicleRepo.findById(id).orElseThrow(() -> new RuntimeException("Missing vehicle report not found")); if (!ownerEmail.equalsIgnoreCase(m.getOwnerEmail())) throw new RuntimeException("Access denied"); m.setCollectionCode(null); m.setCollectionCodeExpiresAt(null); return ApiResponse.ok("Collection code cancelled", missingVehicleRepo.save(m)); }

    public ApiResponse<MissingVehicle> closeWithCode(Long id, String code, String officerId, String stationId) {
        MissingVehicle m = missingVehicleRepo.findById(id).orElseThrow(() -> new RuntimeException("Missing vehicle report not found"));
        if (!m.getStationId().equals(stationId) || m.getStatus() != MissingVehicle.MissingStatus.READY_FOR_COLLECTION || m.getCollectionCodeExpiresAt() == null || LocalDateTime.now().isAfter(m.getCollectionCodeExpiresAt()) || !code.equals(m.getCollectionCode()))
            throw new RuntimeException("Invalid or expired collection code");
        m.setStatus(MissingVehicle.MissingStatus.CLOSED);
        m.setResolvedAt(LocalDateTime.now());
        m.setCollectionCode(null);
        missingVehicleRepo.save(m);
        String ref = "MV-" + LocalDateTime.now().getYear() + "-" + String.format("%04d", m.getId());
        emailService.sendMissingVehicleEmail(
                m.getOwnerEmail(),
                "Case closed — Your vehicle " + m.getVehicleNumber() + " has been returned",
                "Dear <b>" + m.getOwnerName() + "</b>,<br><br>" +
                "Your vehicle <b>" + m.getVehicleNumber() + "</b> has been successfully returned and the missing vehicle case is now <b>closed</b>.<br><br>" +
                "Case Reference: <b>" + ref + "</b><br><br>" +
                "Thank you for your patience. Drive safe!"
        );
        logService.log("MISSING_VEHICLE_CLOSED", officerId, "POLICE", "missing_vehicles", id.toString(), Map.of("station", stationId));
        return ApiResponse.ok("Case closed", m);
    }

    public ApiResponse<Vehicle> getOwnedVehicle(String vehicleNumber, String ownerEmail) {
        Vehicle vehicle = vehicleRepo.findByVehicleNumber(vehicleNumber)
                .orElseThrow(() -> new RuntimeException("Vehicle not found"));
        if (!ownerEmail.equalsIgnoreCase(vehicle.getOwnerEmail())) {
            return ApiResponse.error("You do not have access to this vehicle");
        }
        return ApiResponse.ok("Vehicle found", vehicle);
    }

    public List<Vehicle> getVehiclesByOwnerEmail(String ownerEmail) {
        return vehicleRepo.findByOwnerEmail(ownerEmail);
    }

    public List<Vehicle> getAllVehicles() {
        return vehicleRepo.findAll();
    }

    public ApiResponse<Vehicle> lookupVehicle(String vehicleNumber, Long userId) {
        Vehicle vehicle = vehicleRepo.findByVehicleNumber(vehicleNumber)
                .orElseThrow(() -> new RuntimeException("Vehicle not found: " + vehicleNumber));
        logService.log("VEHICLE_LOOKUP", userId.toString(), "CITIZEN", "vehicles", vehicleNumber, Map.of());
        return ApiResponse.ok("Vehicle found", vehicle);
    }
}
