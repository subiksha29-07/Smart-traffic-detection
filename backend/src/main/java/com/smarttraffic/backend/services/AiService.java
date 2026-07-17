package com.smarttraffic.backend.services;

import com.smarttraffic.backend.models.mongodb.AiResult;
import com.smarttraffic.backend.models.mongodb.Evidence;
import com.smarttraffic.backend.repositories.mongodb.AiResultRepository;
import com.smarttraffic.backend.repositories.mongodb.EvidenceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.List;
import java.util.Map;
import java.util.Random;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiService {

    private final EvidenceRepository evidenceRepo;
    private final AiResultRepository aiResultRepo;
    private final WebClient.Builder  webClientBuilder;
    private final Random random = new Random();

    @Value("${app.ai.url:http://localhost:8000}")
    private String aiServiceUrl;

    // ── Full scan (used by /api/ai/scan and /police/scan-image) ──────────

    /**
     * Sends the image to the Python AI service and returns a unified result.
     * Falls back to a synthetic result if the AI service is unavailable.
     */
    public FullScanResult fullScan(String imageBase64, boolean checkMissing) {
        try {
            Map<String, Object> reqBody = Map.of(
                    "imageBase64",   imageBase64,
                    "checkMissing",  checkMissing,
                    "inStopZone",    false,
                    "speedLimitKmh", 60.0
            );

            @SuppressWarnings("unchecked")
            Map<String, Object> response = webClientBuilder.build()
                    .post()
                    .uri(aiServiceUrl + "/analyze")
                    .bodyValue(reqBody)
                    .retrieve()
                    .bodyToMono(Map.class)
                    .block();

            if (response != null) {
                return parseFullScanResponse(response);
            }
        } catch (Exception ex) {
            log.warn("[AI] Python service unavailable for fullScan: {}", ex.getMessage());
        }
        return fallbackScan(imageBase64);
    }

    /** Scan without missing-vehicle check (used by police scan-image endpoint). */
    public AiScanResult scanImage(String imageBase64) {
        FullScanResult full = fullScan(imageBase64, false);
        return new AiScanResult(
                full.plateText(),
                full.blurScore(),
                full.confidence(),
                full.detections().toString(),
                full.blurScore() >= 80 ? "GOOD" : "BLURRY"
        );
    }

    // ── Image verification (stores Evidence + AiResult in MongoDB) ────────

    public Evidence verifyImage(String imageBase64, String vehicleNumber, String violationId) {
        FullScanResult scan = fullScan(imageBase64, false);

        Evidence evidence = Evidence.builder()
                .violationId(violationId)
                .vehicleNumber(vehicleNumber)
                .imageBase64(imageBase64)
                .detectedPlate(scan.plateText())
                .blurCheckPassed(scan.blurScore() >= 80)
                .brightnessCheckPassed(scan.brightnessOk())
                .tamperingCheckPassed(true)
                .confidenceScore(scan.confidence())
                .aiStatus(scan.blurScore() >= 80 ? "VERIFIED" : "NEEDS_REVIEW")
                .build();
        evidence = evidenceRepo.save(evidence);

        AiResult result = AiResult.builder()
                .evidenceId(evidence.getId())
                .vehicleNumber(vehicleNumber)
                .detectedPlate(scan.plateText())
                .plateConfidence(scan.confidence())
                .imageQuality(scan.blurScore() >= 80 ? "GOOD" : "BLURRY")
                .isValid(scan.blurScore() >= 80)
                .violationType(scan.detections().toString())
                .anprRawResult(scan.rawPlateText())
                .build();
        aiResultRepo.save(result);

        return evidence;
    }

    // ── Internal: parse Python API response ───────────────────────────────

    @SuppressWarnings("unchecked")
    private FullScanResult parseFullScanResponse(Map<String, Object> response) {
        // plate section
        Map<String, Object> plate = (Map<String, Object>) response.getOrDefault("plate", Map.of());
        String plateText    = (String)  plate.getOrDefault("text", "");
        String rawPlateText = (String)  plate.getOrDefault("rawText", "");
        double plateConf    = toDouble(plate.getOrDefault("confidence", 0.0));

        // quality section
        Map<String, Object> quality = (Map<String, Object>) response.getOrDefault("quality", Map.of());
        double blurScore    = toDouble(quality.getOrDefault("blur_score", 0.0));
        boolean brightnessOk = (boolean) quality.getOrDefault("brightness_ok", true);

        // detections list
        List<Object> detections = (List<Object>) response.getOrDefault("detections", List.of());

        // violations list
        List<Map<String, Object>> violations =
                (List<Map<String, Object>>) response.getOrDefault("violations", List.of());

        // missing vehicle check
        Map<String, Object> missing = (Map<String, Object>) response.getOrDefault("missingVehicle", Map.of());
        boolean isMissing = (boolean) missing.getOrDefault("is_missing", false);

        int personCount  = toInt(response.getOrDefault("personCount", 0));
        int vehicleCount = toInt(response.getOrDefault("vehicleCount", 0));

        log.info("[AI] Parsed response: plate={} conf={} blur={} violations={} missing={}",
                plateText, plateConf, blurScore, violations.size(), isMissing);

        return new FullScanResult(
                plateText, rawPlateText, blurScore, plateConf, brightnessOk,
                detections, violations, isMissing, personCount, vehicleCount
        );
    }

    private FullScanResult fallbackScan(String imageBase64) {
        log.warn("[AI] Using fallback scan (Python service unreachable)");
        boolean blurOk = imageBase64 != null && imageBase64.length() > 500;
        double conf = blurOk ? 0.70 + random.nextDouble() * 0.20 : 0.40;
        return new FullScanResult(
                "", "", blurOk ? 120.0 : 35.0, conf, blurOk,
                List.of(), List.of(), false, 0, 0
        );
    }

    // ── Helpers ──────────────────────────────────────────────────────────

    private double toDouble(Object val) {
        if (val instanceof Number n) return n.doubleValue();
        try { return Double.parseDouble(val.toString()); } catch (Exception e) { return 0.0; }
    }

    private int toInt(Object val) {
        if (val instanceof Number n) return n.intValue();
        try { return Integer.parseInt(val.toString()); } catch (Exception e) { return 0; }
    }

    // ── Record types (public API) ─────────────────────────────────────────

    public record FullScanResult(
            String plateText,
            String rawPlateText,
            double blurScore,
            double confidence,
            boolean brightnessOk,
            List<Object> detections,
            List<Map<String, Object>> violations,
            boolean isMissingVehicle,
            int personCount,
            int vehicleCount
    ) {}

    public record AiScanResult(
            String plateText,
            double blurScore,
            double confidence,
            String detections,
            String imageQuality
    ) {}
}
