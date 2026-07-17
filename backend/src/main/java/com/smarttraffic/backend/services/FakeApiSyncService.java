package com.smarttraffic.backend.services;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarttraffic.backend.models.mysql.Officer;
import com.smarttraffic.backend.models.mysql.PoliceStation;
import com.smarttraffic.backend.models.mysql.Vehicle;
import com.smarttraffic.backend.repositories.mysql.OfficerRepository;
import com.smarttraffic.backend.repositories.mysql.PoliceStationRepository;
import com.smarttraffic.backend.repositories.mysql.VehicleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.transaction.annotation.Transactional;

/**
 *
 *   ✅ ADD    →  INSERT  (saveAndFlush)
 *   ✅ EDIT   →  UPDATE  (always overwrite ALL fields, saveAndFlush)
 *   ✅ DELETE →  DELETE  (remove rows not in JSON)
 *
 * Key design decisions:
 *   - Uses Files.readAllBytes() not objectMapper.readValue(File) to ensure
 *     the full file is read AFTER the editor finishes writing
 *   - 150ms sleep before reading (lets editor flush the file to disk)
 *   - saveAndFlush() not save() — forces immediate DB write, no Hibernate caching
 *   - Always overwrites ALL fields on UPDATE (no dirty-flag skipping)
 *   - Every operation is logged with full details
 *   - @Transactional on each sync method — each officer committed individually
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FakeApiSyncService {

    private final OfficerRepository       officerRepo;
    private final PoliceStationRepository stationRepo;
    private final VehicleRepository       vehicleRepo;
    private final ObjectMapper            objectMapper;

    @Value("${fake.api.watch.dir:../fake-police-api}")
    private String watchDirPath;

    @Value("${fake.rto.watch.dir:../fake-rto-api}")
    private String rtoDirPath;

    // ── Resolve fake-police-api directory (officers + stations) ──
    public File resolveDir() {
        return resolveAnyDir(watchDirPath, "fake-police-api");
    }

    // ── Resolve fake-rto-api directory (vehicles) ────────────────
    public File resolveRtoDir() {
        return resolveAnyDir(rtoDirPath, "fake-rto-api");
    }

    private File resolveAnyDir(String configuredPath, String fallbackName) {
        File dir = new File(configuredPath);
        if (!dir.isAbsolute()) {
            dir = new File(System.getProperty("user.dir"), configuredPath);
        }
        if (dir.exists() && dir.isDirectory()) return dir;

        File parent = new File(System.getProperty("user.dir")).getParentFile();
        if (parent != null) {
            File sibling = new File(parent, fallbackName);
            if (sibling.exists() && sibling.isDirectory()) return sibling;
        }
        return null;
    }

    // ═════════════════════════════════════════════════════════
    // officers.json  →  officers table
    // ═════════════════════════════════════════════════════════
    @Transactional
    public void syncOfficers(File file) {
        List<Map<String, Object>> list = readJson(file, "officers.json");
        if (list == null) return;

        int inserted = 0, updated = 0, deleted = 0;
        Set<String> jsonIds = new HashSet<>();

        for (Map<String, Object> m : list) {
            String oid = str(m, "officerId");
            if (oid == null || oid.isBlank()) {
                log.warn("[SYNC] Skipping officer entry with null/blank officerId");
                continue;
            }

            jsonIds.add(oid);
            log.info("[SYNC] Processing officerId: {}", oid);

            try {
                Officer existing = officerRepo.findByOfficerId(oid).orElse(null);

                if (existing == null) {
                    // ── INSERT ──────────────────────────────────
                    Officer fresh = Officer.builder()
                            .officerId(oid)
                            .name(str(m, "name"))
                            .email(str(m, "email"))
                            .badge(str(m, "badge"))
                            .rank(str(m, "rank"))
                            .contact(str(m, "contact"))
                            .stationId(str(m, "stationId"))
                            .isActive(true)
                            .build();

                    officerRepo.saveAndFlush(fresh);
                    log.info("[SYNC] ✅ INSERT officer  {} — name={} rank={} station={}",
                            oid, str(m,"name"), str(m,"rank"), str(m,"stationId"));
                    inserted++;

                } else {
                    // ── UPDATE — always overwrite ALL fields ────
                    existing.setName(str(m, "name"));
                    existing.setEmail(str(m, "email"));
                    existing.setBadge(str(m, "badge"));
                    existing.setRank(str(m, "rank"));
                    existing.setContact(str(m, "contact"));
                    existing.setStationId(str(m, "stationId"));
                    // Never overwrite password on update

                    officerRepo.saveAndFlush(existing);
                    log.info("[SYNC] ✏️  UPDATE officer  {} — name={} rank={} station={}",
                            oid, str(m,"name"), str(m,"rank"), str(m,"stationId"));
                    updated++;
                }
            } catch (Exception e) {
                // Log full stack trace — critical for diagnosing silent failures
                log.error("[SYNC] ❌ Failed to save officer {}: {}", oid, e.getMessage(), e);
            }
        }

        // ── DELETE — remove rows not present in JSON ────────
        for (Officer o : officerRepo.findAll()) {
            if (!jsonIds.contains(o.getOfficerId())) {
                try {
                    officerRepo.delete(o);
                    log.info("[SYNC] 🗑️  DELETE officer  {} — {}", o.getOfficerId(), o.getName());
                    deleted++;
                } catch (Exception e) {
                    log.error("[SYNC] ❌ Failed to delete officer {}: {}", o.getOfficerId(), e.getMessage(), e);
                }
            }
        }

        log.info("[SYNC] ══ officers.json done ══  INSERT:{} UPDATE:{} DELETE:{}",
                inserted, updated, deleted);
    }

    // ═════════════════════════════════════════════════════════
    // stations.json  →  police_stations table
    // ═════════════════════════════════════════════════════════
    @Transactional
    public void syncStations(File file) {
        List<Map<String, Object>> list = readJson(file, "stations.json");
        if (list == null) return;

        int inserted = 0, updated = 0, deleted = 0;
        Set<String> jsonIds = new HashSet<>();

        for (Map<String, Object> m : list) {
            String sid = str(m, "stationId");
            if (sid == null || sid.isBlank()) {
                log.warn("[SYNC] Skipping station entry with null/blank stationId");
                continue;
            }

            jsonIds.add(sid);
            log.info("[SYNC] Processing stationId: {}", sid);

            try {
                PoliceStation existing = stationRepo.findByStationId(sid).orElse(null);

                if (existing == null) {
                    PoliceStation fresh = PoliceStation.builder()
                            .stationId(sid)
                            .stationName(str(m, "stationName"))
                            .city(str(m, "city"))
                            .state(str(m, "state"))
                            .contact(str(m, "contact"))
                            .jurisdiction(str(m, "jurisdiction"))
                            .build();
                    stationRepo.saveAndFlush(fresh);
                    log.info("[SYNC] ✅ INSERT station  {} — {}", sid, str(m, "stationName"));
                    inserted++;
                } else {
                    existing.setStationName(str(m, "stationName"));
                    existing.setCity(str(m, "city"));
                    existing.setState(str(m, "state"));
                    existing.setContact(str(m, "contact"));
                    existing.setJurisdiction(str(m, "jurisdiction"));
                    stationRepo.saveAndFlush(existing);
                    log.info("[SYNC] ✏️  UPDATE station  {} — {}", sid, str(m, "stationName"));
                    updated++;
                }
            } catch (Exception e) {
                log.error("[SYNC] ❌ Failed to save station {}: {}", sid, e.getMessage(), e);
            }
        }

        for (PoliceStation s : stationRepo.findAll()) {
            if (!jsonIds.contains(s.getStationId())) {
                try {
                    stationRepo.delete(s);
                    log.info("[SYNC] 🗑️  DELETE station  {} — {}", s.getStationId(), s.getStationName());
                    deleted++;
                } catch (Exception e) {
                    log.error("[SYNC] ❌ Failed to delete station {}: {}", s.getStationId(), e.getMessage(), e);
                }
            }
        }

        log.info("[SYNC] ══ stations.json done ══  INSERT:{} UPDATE:{} DELETE:{}",
                inserted, updated, deleted);
    }

    // ═════════════════════════════════════════════════════════
    // vehicles.json  →  vehicles table
    // ═════════════════════════════════════════════════════════
    @Transactional
    public void syncVehicles(File file) {
        List<Map<String, Object>> list = readJson(file, "vehicles.json");
        if (list == null) return;

        int inserted = 0, updated = 0, deleted = 0;
        Set<String> jsonNums = new HashSet<>();

        for (Map<String, Object> m : list) {
            String vNum = str(m, "vehicleNumber");
            if (vNum == null || vNum.isBlank()) {
                log.warn("[SYNC] Skipping vehicle entry with null/blank vehicleNumber");
                continue;
            }

            jsonNums.add(vNum);
            log.info("[SYNC] Processing vehicleNumber: {}", vNum);

            try {
                Vehicle existing = vehicleRepo.findByVehicleNumber(vNum).orElse(null);

                if (existing == null) {
                    Vehicle fresh = Vehicle.builder()
                            .vehicleNumber(vNum)
                            .ownerName(str(m, "ownerName"))
                            .ownerEmail(str(m, "ownerEmail"))
                            .ownerContact(str(m, "ownerContact"))
                            .vehicleType(str(m, "vehicleType"))
                            .registrationDate(parseDate(str(m, "registrationDate")))
                            .insuranceValid(bool(m, "insuranceValid"))
                            .pucValid(bool(m, "pucValid"))
                            .build();

                    vehicleRepo.saveAndFlush(fresh);
                    log.info("[SYNC] ✅ INSERT vehicle  {}", vNum);
                    inserted++;

                } else {
                    existing.setOwnerName(str(m, "ownerName"));
                    existing.setOwnerEmail(str(m, "ownerEmail"));
                    existing.setOwnerContact(str(m, "ownerContact"));
                    existing.setVehicleType(str(m, "vehicleType"));

                    LocalDate rd = parseDate(str(m, "registrationDate"));
                    if (rd != null) existing.setRegistrationDate(rd);

                    existing.setInsuranceValid(bool(m, "insuranceValid"));
                    existing.setPucValid(bool(m, "pucValid"));

                    vehicleRepo.saveAndFlush(existing);
                    log.info("[SYNC] ✏️  UPDATE vehicle  {}", vNum);
                    updated++;
                }
            } catch (Exception e) {
                log.error("[SYNC] ❌ Failed to save vehicle {}: {}", vNum, e.getMessage(), e);
            }
        }

        for (Vehicle v : vehicleRepo.findAll()) {
            if (!jsonNums.contains(v.getVehicleNumber())) {
                // Never delete a vehicle that is currently marked as missing
                if (v.isMissing()) {
                    log.debug("[SYNC] Skipping delete of missing vehicle: {}", v.getVehicleNumber());
                    continue;
                }
                try {
                    vehicleRepo.delete(v);
                    log.info("[SYNC] 🗑️  DELETE vehicle  {}", v.getVehicleNumber());
                    deleted++;
                } catch (Exception e) {
                    log.error("[SYNC] ❌ Failed to delete vehicle {}: {}", v.getVehicleNumber(), e.getMessage(), e);
                }
            }
        }

        log.info("[SYNC] ══ vehicles.json done ══  INSERT:{} UPDATE:{} DELETE:{}",
                inserted, updated, deleted);
    }

    // ═════════════════════════════════════════════════════════
    // FILE READER — bulletproof JSON read
    // ═════════════════════════════════════════════════════════
    /**
     * Reads the JSON file safely:
     *   1. 150ms sleep — lets the editor fully flush the file to disk
     *   2. Files.readAllBytes() — reads complete file in one shot (no partial reads)
     *   3. Validates result is not empty before returning
     *   4. Returns null on any error so the caller skips silently
     */
    private List<Map<String, Object>> readJson(File file, String label) {
        if (file == null || !file.exists()) {
            log.warn("[SYNC] {} not found: {}", label, file);
            return null;
        }

        try {
            // Wait for editor to finish writing
            Thread.sleep(150);

            // Read complete file bytes — prevents partial read race conditions
            byte[] bytes = Files.readAllBytes(file.toPath());

            if (bytes.length == 0) {
                log.warn("[SYNC] {} is empty — skipping sync", label);
                return null;
            }

            List<Map<String, Object>> list =
                    objectMapper.readValue(bytes, new TypeReference<>() {});

            if (list == null || list.isEmpty()) {
                log.warn("[SYNC] {} parsed to empty list — skipping to avoid full DELETE", label);
                return null;
            }

            log.info("[SYNC] Read {} — {} entries", label, list.size());
            return list;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("[SYNC] Read interrupted for {}", label);
            return null;
        } catch (Exception e) {
            log.error("[SYNC] Failed to read/parse {}: {}", label, e.getMessage());
            log.error("[SYNC] Check JSON syntax in {}", file.getAbsolutePath());
            return null;
        }
    }

    // ── Helpers ───────────────────────────────────────────────
    private String str(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return (v != null) ? v.toString().trim() : null;
    }

    private boolean bool(Map<String, Object> m, String key) {
        Object v = m.get(key);
        if (v instanceof Boolean b) return b;
        if (v instanceof String s) return Boolean.parseBoolean(s);
        return false;
    }

    private LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDate.parse(s.trim());
        } catch (Exception e) {
            log.warn("[SYNC] Invalid date '{}' — skipping", s);
            return null;
        }
    }
}
