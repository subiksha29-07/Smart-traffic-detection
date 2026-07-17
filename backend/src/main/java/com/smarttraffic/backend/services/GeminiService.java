package com.smarttraffic.backend.services;

import com.smarttraffic.backend.utils.ViolationRecommendationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Calls the Gemini API to generate personalized safety recommendations
 * for traffic violations. Falls back to ViolationRecommendationService
 * if Gemini is unavailable or the key is not configured.
 */
@Service
@Slf4j
public class GeminiService {

    private static final String GEMINI_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent";

    private final WebClient webClient;
    private final String apiKey;

    public GeminiService(
            WebClient.Builder webClientBuilder,
            @Value("${gemini.api.key:}") String apiKey) {
        this.webClient = webClientBuilder.build();
        this.apiKey    = apiKey;
    }

    /**
     * Returns a Gemini-generated, personalized safety recommendation.
     * Falls back to the static map if Gemini is unavailable.
     *
     * @param violationType          e.g. "NO_HELMET", "SIGNAL_JUMPING"
     * @param vehicleNumber          the offending vehicle's plate
     * @param previousViolationCount how many times this vehicle has committed this violation before
     */
    public String getViolationRecommendation(String violationType,
                                             String vehicleNumber,
                                             int previousViolationCount) {

        // If no API key is configured, use the static fallback immediately
        if (apiKey == null || apiKey.isBlank() || apiKey.equals("your_actual_key_here")) {
            log.debug("[Gemini] No API key — using static fallback for {}", violationType);
            return fallback(violationType);
        }

        try {
            String ordinal = ordinal(previousViolationCount + 1);
            String prompt = String.format(
                    "You are a road safety advisor in India. " +
                    "Vehicle %s has been caught for %s. " +
                    "This is their %s offence of this type. " +
                    "Give a short, firm, personalized safety recommendation in 2-3 sentences. " +
                    "Mention the relevant Motor Vehicles Act section and the consequence for repeat offences. " +
                    "Be direct and human, not robotic. Do not use bullet points or headers.",
                    vehicleNumber, violationType.replace("_", " "), ordinal);

            Map<String, Object> requestBody = Map.of(
                    "contents", List.of(
                            Map.of("parts", List.of(
                                    Map.of("text", prompt)))));

            String response = webClient.post()
                    .uri(GEMINI_URL + "?key=" + apiKey)
                    .header("Content-Type", "application/json")
                    .bodyValue(requestBody)
                    .retrieve()
                    .bodyToMono(Map.class)
                    .timeout(Duration.ofSeconds(8))
                    .map(this::extractText)
                    .block();

            if (response != null && !response.isBlank()) {
                log.debug("[Gemini] Recommendation generated for {} vehicle {}", violationType, vehicleNumber);
                return response.trim();
            }
        } catch (Exception e) {
            log.warn("[Gemini] API call failed for {} — using static fallback. Reason: {}", violationType, e.getMessage());
        }

        return fallback(violationType);
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private String extractText(Map<?, ?> body) {
        try {
            List<?> candidates = (List<?>) body.get("candidates");
            Map<?, ?> content  = (Map<?, ?>) ((Map<?, ?>) candidates.get(0)).get("content");
            List<?> parts      = (List<?>) content.get("parts");
            return (String) ((Map<?, ?>) parts.get(0)).get("text");
        } catch (Exception e) {
            log.warn("[Gemini] Could not parse response: {}", e.getMessage());
            return null;
        }
    }

    private String fallback(String violationType) {
        return ViolationRecommendationService.getRecommendation(violationType).text();
    }

    private static String ordinal(int n) {
        return switch (n) {
            case 1  -> "1st";
            case 2  -> "2nd";
            case 3  -> "3rd";
            default -> n + "th";
        };
    }
}
