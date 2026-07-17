package com.smarttraffic.backend.config;

import com.smarttraffic.backend.services.FakeApiSyncService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.File;
import java.nio.file.*;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Real-time sync watcher for all fake-API JSON files.
 *
 * Maps:
 *   officers.json  →  fake-police-api/  →  officers table
 *   stations.json  →  fake-police-api/  →  police_stations table
 *   vehicles.json  →  fake-rto-api/     →  vehicles table
 *
 * Uses THREE layers:
 *   [1] OS WatchService  — fires instantly on file save
 *   [2] Poll every 2s    — compares lastModified + size
 *   [3] Force every 5s   — unconditional sync as safety net
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class FakeApiWatcher {

    private final FakeApiSyncService syncService;

    @Value("${fake.api.watch.dir:../fake-police-api}")
    private String policeDirPath;

    @Value("${fake.rto.watch.dir:../fake-rto-api}")
    private String rtoDirPath;

    // filename → File object (resolved once, used everywhere)
    private final Map<String, File> watchedFiles = new LinkedHashMap<>();

    // Polling state
    private final ConcurrentHashMap<String, Long> lastModified = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> lastSize     = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> lastSync     = new ConcurrentHashMap<>();
    private static final long DEBOUNCE_MS = 300;

    private WatchService        watchService;
    private Thread              watchThread;
    private final AtomicBoolean running = new AtomicBoolean(true);

    // ── Startup ───────────────────────────────────────────────
    @PostConstruct
    public void initialize() {
        resolveAllFiles();
        startOsWatcher();
    }

    /**
     * Resolve every JSON file to its absolute File path.
     * Tries configured relative path first, then sibling-directory fallback.
     */
    private void resolveAllFiles() {
        File policeDir = resolveDir(policeDirPath, "fake-police-api");
        File rtoDir    = resolveDir(rtoDirPath,    "fake-rto-api");

        log.info("══════════════════════════════════════════════════");
        log.info("🗂  FAKE API WATCHER — directory resolution");
        log.info("   fake-police-api : {}", policeDir != null ? policeDir.getAbsolutePath() : "NOT FOUND");
        log.info("   fake-rto-api    : {}", rtoDir    != null ? rtoDir.getAbsolutePath()    : "NOT FOUND");
        log.info("══════════════════════════════════════════════════");

        if (policeDir != null) {
            register("officers.json", policeDir);
            register("stations.json", policeDir);
        }
        if (rtoDir != null) {
            register("vehicles.json", rtoDir);
        }

        if (watchedFiles.isEmpty()) {
            log.error("❌ No JSON files resolved — sync will not work. Check application.properties paths.");
        }
    }

    private void register(String filename, File dir) {
        File f = new File(dir, filename);
        watchedFiles.put(filename, f);
        log.info("   ✅ {} → {}", filename, f.getAbsolutePath());
        // Seed initial timestamps so first poll doesn't trigger spurious sync
        lastModified.put(filename, f.exists() ? f.lastModified() : 0L);
        lastSize    .put(filename, f.exists() ? f.length()       : 0L);
    }

    private File resolveDir(String configuredPath, String fallbackName) {
        // 1. Try configured path (absolute or relative to working dir)
        File dir = new File(configuredPath);
        if (!dir.isAbsolute()) {
            dir = new File(System.getProperty("user.dir"), configuredPath);
        }
        if (dir.exists() && dir.isDirectory()) return dir;

        // 2. Auto-detect: look for folder next to wherever user.dir is
        File parent = new File(System.getProperty("user.dir")).getParentFile();
        if (parent != null) {
            File sibling = new File(parent, fallbackName);
            if (sibling.exists() && sibling.isDirectory()) return sibling;
        }

        // 3. Last resort: check project root directly
        File root = new File("D:\\smart-traffic-violation\\" + fallbackName);
        if (root.exists() && root.isDirectory()) return root;

        return null;
    }

    // ── [1] OS WatchService ───────────────────────────────────
    private void startOsWatcher() {
        if (watchedFiles.isEmpty()) return;

        watchThread = new Thread(() -> {
            try {
                watchService = FileSystems.getDefault().newWatchService();

                // Register unique parent directories
                watchedFiles.values().stream()
                        .map(File::getParentFile)
                        .filter(d -> d != null && d.exists())
                        .distinct()
                        .forEach(dir -> {
                            try {
                                dir.toPath().register(watchService,
                                        StandardWatchEventKinds.ENTRY_CREATE,
                                        StandardWatchEventKinds.ENTRY_MODIFY,
                                        StandardWatchEventKinds.ENTRY_DELETE);
                                log.info("🔍 Watching: {}", dir.getAbsolutePath());
                            } catch (Exception e) {
                                log.warn("⚠️  Could not watch {}: {}", dir, e.getMessage());
                            }
                        });

                log.info("🚀 OS WatchService active");
                watchLoop();

            } catch (Exception e) {
                log.error("❌ OS Watcher failed — poll fallback covers this: {}", e.getMessage());
            }
        }, "fake-api-watcher");

        watchThread.setDaemon(false);
        watchThread.start();
    }

    private void watchLoop() {
        while (running.get()) {
            WatchKey key;
            try {
                key = watchService.take();
            } catch (InterruptedException | ClosedWatchServiceException e) {
                break;
            }

            for (WatchEvent<?> event : key.pollEvents()) {
                WatchEvent.Kind<?> kind = event.kind();
                if (kind == StandardWatchEventKinds.OVERFLOW) {
                    forceFullSync();
                    continue;
                }

                @SuppressWarnings("unchecked")
                WatchEvent<Path> pe = (WatchEvent<Path>) event;
                if (pe.context() == null) continue;

                String filename = pe.context().getFileName().toString();
                log.info("🔥 OS EVENT: {} → {}", kind.name(), filename);

                if (!watchedFiles.containsKey(filename)) continue;
                if (kind == StandardWatchEventKinds.ENTRY_DELETE) continue;

                triggerSync(filename);
            }

            if (!key.reset()) {
                log.warn("⚠️  WatchKey invalid — restarting OS watcher");
                startOsWatcher();
                break;
            }
        }
    }

    // ── [2] Poll every 2s ─────────────────────────────────────
    @Scheduled(fixedRate = 2_000, initialDelay = 3_000)
    public void poll() {
        for (Map.Entry<String, File> e : watchedFiles.entrySet()) {
            String filename = e.getKey();
            File   file     = e.getValue();
            if (!file.exists()) continue;

            long ts   = file.lastModified();
            long size = file.length();
            Long kTs  = lastModified.get(filename);
            Long kSz  = lastSize.get(filename);

            if (kTs == null || kSz == null) {
                lastModified.put(filename, ts);
                lastSize    .put(filename, size);
                continue;
            }

            if (ts > kTs || size != kSz) {
                log.info("[POLL] 🔄 {} changed (ts:{} sz:{}) — syncing", filename, ts, size);
                lastModified.put(filename, ts);
                lastSize    .put(filename, size);
                triggerSync(filename);
            }
        }
    }

    // ── [3] Force sync every 5s ───────────────────────────────
    @Scheduled(fixedRate = 5_000, initialDelay = 10_000)
    public void forceFullSync() {
        log.debug("[FORCE] unconditional sync — {} files", watchedFiles.size());
        for (Map.Entry<String, File> e : watchedFiles.entrySet()) {
            if (e.getValue().exists()) dispatch(e.getKey(), e.getValue());
        }
    }

    // ── Debounce + dispatch ───────────────────────────────────
    private void triggerSync(String filename) {
        long now  = System.currentTimeMillis();
        Long last = lastSync.get(filename);
        if (last != null && (now - last) < DEBOUNCE_MS) return;
        lastSync.put(filename, now);
        File f = watchedFiles.get(filename);
        if (f != null && f.exists()) dispatch(filename, f);
    }

    private void dispatch(String filename, File file) {
        try {
            log.info("━━ [SYNC] {} → {}", filename, file.getAbsolutePath());
            switch (filename) {
                case "officers.json" -> syncService.syncOfficers(file);
                case "stations.json" -> syncService.syncStations(file);
                case "vehicles.json" -> syncService.syncVehicles(file);
            }
            log.info("━━ [DONE] {}", filename);
        } catch (Exception e) {
            log.error("━━ [FAIL] {}: {}", filename, e.getMessage(), e);
        }
    }

    @PreDestroy
    public void shutdown() {
        running.set(false);
        try {
            if (watchService != null) watchService.close();
            if (watchThread  != null) watchThread.interrupt();
        } catch (Exception ignored) {}
    }
}
