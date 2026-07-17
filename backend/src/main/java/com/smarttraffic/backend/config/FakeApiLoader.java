package com.smarttraffic.backend.config;

import com.smarttraffic.backend.services.FakeApiSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Runs ONCE on startup — performs initial full sync from
 * fake-police-api JSON files → MySQL.
 *
 * NO dependency on FakeApiWatcher — uses syncService.resolveDir()
 * directly to avoid circular bean dependency.
 *
 * After this completes, FakeApiWatcher handles real-time changes.
 */
@Component
@Order(2)
@RequiredArgsConstructor
@Slf4j
public class FakeApiLoader implements CommandLineRunner {

    // Only FakeApiSyncService is injected — no FakeApiWatcher here.
    // This breaks the circular dependency that caused the startup failure.
    private final FakeApiSyncService syncService;

    @Override
    public void run(String... args) {
        log.info("[LOADER] ── Initial sync: fake APIs → MySQL ──────────");

        // fake-police-api → officers + stations
        File policeDir = syncService.resolveDir();
        if (policeDir != null) {
            log.info("[LOADER] Police API dir: {}", policeDir.getAbsolutePath());
            syncService.syncOfficers(new File(policeDir, "officers.json"));
            syncService.syncStations(new File(policeDir, "stations.json"));
        } else {
            log.warn("[LOADER] fake-police-api not found — using classpath fallback");
            syncService.syncOfficers(toTemp("/fake-data/officers.json", "officers"));
            syncService.syncStations(toTemp("/fake-data/stations.json", "stations"));
        }

        // fake-rto-api → vehicles (separate directory!)
        File rtoDir = syncService.resolveRtoDir();
        if (rtoDir != null) {
            log.info("[LOADER] RTO API dir: {}", rtoDir.getAbsolutePath());
            syncService.syncVehicles(new File(rtoDir, "vehicles.json"));
        } else {
            log.warn("[LOADER] fake-rto-api not found — using classpath fallback");
            syncService.syncVehicles(toTemp("/fake-data/vehicles.json", "vehicles"));
        }

        log.info("[LOADER] ── Initial sync complete ──────────────────────────");
    }

    /** Copy a classpath resource to a temp File so FakeApiSyncService can read it */
    private File toTemp(String resource, String prefix) {
        try (InputStream is = getClass().getResourceAsStream(resource)) {
            if (is == null) {
                log.warn("[LOADER] Classpath resource missing: {}", resource);
                return new File("__missing__");
            }
            File tmp = File.createTempFile(prefix + "-", ".json");
            tmp.deleteOnExit();
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                is.transferTo(out);
            }
            return tmp;
        } catch (Exception e) {
            log.error("[LOADER] Failed to read {}: {}", resource, e.getMessage());
            return new File("__missing__");
        }
    }
}
