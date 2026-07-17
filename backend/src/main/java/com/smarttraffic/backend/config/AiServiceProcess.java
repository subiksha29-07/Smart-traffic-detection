package com.smarttraffic.backend.config;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Manages the Python AI service process lifecycle.
 *
 * - Starts the AI service automatically when the Spring Boot app is ready.
 * - Checks every 30 seconds if it's still alive; restarts if not.
 * - Shuts it down cleanly when Spring Boot stops.
 *
 * The AI service is launched using the venv Python/uvicorn inside ai-services/venv,
 * falling back to the system Python if the venv is not found.
 */
@Component
@Slf4j
public class AiServiceProcess {

    @Value("${app.ai.url:http://localhost:8000}")
    private String aiServiceUrl;

    @Value("${app.ai.service.dir:../ai-services}")
    private String aiServiceDir;

    @Value("${app.ai.service.enabled:true}")
    private boolean enabled;

    private Process process;
    private volatile boolean shuttingDown = false;

    // ── Start on application ready ────────────────────────────────────────
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        if (!enabled) {
            log.info("[AI-PROC] Auto-start disabled (app.ai.service.enabled=false)");
            return;
        }
        // Always kill any existing process and start fresh with venv Python
        killExistingOnPort();
        startAiService();
    }

    // ── Health check every 30 seconds ─────────────────────────────────────
    @Scheduled(fixedDelay = 30_000, initialDelay = 45_000)
    public void keepAlive() {
        if (!enabled || shuttingDown) return;

        if (!isAiServiceReachable()) {
            log.warn("[AI-PROC] AI service unreachable — restarting...");
            startAiService();
        }
    }

    // ── Shutdown ──────────────────────────────────────────────────────────
    @PreDestroy
    public void shutdown() {
        shuttingDown = true;
        if (process != null && process.isAlive()) {
            log.info("[AI-PROC] Stopping AI service process (pid={})", process.pid());
            process.descendants().forEach(ProcessHandle::destroy);
            process.destroy();
            try {
                process.waitFor();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
            }
            log.info("[AI-PROC] AI service stopped");
        }
    }

    // ── Internal ──────────────────────────────────────────────────────────

    /** Kill any process already listening on the AI service port */
    private void killExistingOnPort() {
        String port = extractPort();
        try {
            // Windows: use netstat + taskkill
            Process netstat = new ProcessBuilder("netstat", "-ano").start();
            String output = new String(netstat.getInputStream().readAllBytes());
            for (String line : output.split("\n")) {
                if (line.contains(":" + port) && line.contains("LISTENING")) {
                    String[] parts = line.trim().split("\\s+");
                    String pid = parts[parts.length - 1].trim();
                    if (pid.matches("\\d+") && !pid.equals("0")) {
                        log.info("[AI-PROC] Killing existing process on port {} (pid={})", port, pid);
                        new ProcessBuilder("taskkill", "/PID", pid, "/F").start().waitFor();
                        Thread.sleep(1500);
                    }
                }
            }
        } catch (Exception e) {
            log.debug("[AI-PROC] killExistingOnPort: {}", e.getMessage());
        }
    }

    private void startAiService() {
        if (process != null && process.isAlive()) {
            log.info("[AI-PROC] Stopping existing AI process (pid={}) to restart with venv Python", process.pid());
            process.descendants().forEach(ProcessHandle::destroy);
            process.destroy();
            try { Thread.sleep(2000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }

        killExistingOnPort();

        File workDir = resolveAiServiceDir();
        if (workDir == null) {
            log.error("[AI-PROC] Could not find ai-services directory (configured: {})", aiServiceDir);
            return;
        }

        String python = resolvePythonExecutable(workDir);
        if (python == null) {
            log.error("[AI-PROC] No Python executable found in venv or system PATH");
            return;
        }

        List<String> command = new ArrayList<>();
        command.add(python);
        command.add("-m");
        command.add("uvicorn");
        command.add("main:app");
        command.add("--host");
        command.add("0.0.0.0");
        command.add("--port");
        command.add(extractPort());
        command.add("--log-level");
        command.add("warning");

        log.info("[AI-PROC] Starting AI service: {} in {}", command, workDir.getAbsolutePath());

        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(workDir);
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            process = pb.start();

            log.info("[AI-PROC] AI service process started (pid={})", process.pid());

            // Wait up to 15 seconds for it to become reachable
            waitForStartup(15);

        } catch (IOException e) {
            log.error("[AI-PROC] Failed to start AI service: {}", e.getMessage());
        }
    }

    private void waitForStartup(int maxSeconds) {
        for (int i = 0; i < maxSeconds; i++) {
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            if (isAiServiceReachable()) {
                log.info("[AI-PROC] AI service is up and reachable after {}s", i + 1);
                return;
            }
        }
        log.warn("[AI-PROC] AI service did not become reachable within {}s — it may still be loading models", maxSeconds);
    }

    private boolean isAiServiceReachable() {
        try {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(2))
                    .build();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(aiServiceUrl + "/health"))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            return response.statusCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }

    /** Resolve the ai-services working directory */
    private File resolveAiServiceDir() {
        // Try configured path
        File dir = new File(aiServiceDir);
        if (!dir.isAbsolute()) {
            dir = new File(System.getProperty("user.dir"), aiServiceDir);
        }
        if (dir.exists() && new File(dir, "main.py").exists()) return dir;

        // Try sibling directory
        File parent = new File(System.getProperty("user.dir")).getParentFile();
        if (parent != null) {
            File sibling = new File(parent, "ai-services");
            if (sibling.exists() && new File(sibling, "main.py").exists()) return sibling;
        }

        return null;
    }

    /** Find the Python executable — prefer venv, fall back to system python */
    private String resolvePythonExecutable(File workDir) {
        // Windows venv
        File venvPythonWin = new File(workDir, "venv/Scripts/python.exe");
        if (venvPythonWin.exists()) return venvPythonWin.getAbsolutePath();

        // Unix/Mac venv
        File venvPythonUnix = new File(workDir, "venv/bin/python");
        if (venvPythonUnix.exists()) return venvPythonUnix.getAbsolutePath();

        // System python3
        try {
            Process p = new ProcessBuilder("python3", "--version").start();
            if (p.waitFor() == 0) return "python3";
        } catch (Exception ignored) {}

        // System python
        try {
            Process p = new ProcessBuilder("python", "--version").start();
            if (p.waitFor() == 0) return "python";
        } catch (Exception ignored) {}

        return null;
    }

    /** Extract port number from the AI service URL */
    private String extractPort() {
        try {
            URI uri = URI.create(aiServiceUrl);
            int port = uri.getPort();
            return port > 0 ? String.valueOf(port) : "8000";
        } catch (Exception e) {
            return "8000";
        }
    }
}
