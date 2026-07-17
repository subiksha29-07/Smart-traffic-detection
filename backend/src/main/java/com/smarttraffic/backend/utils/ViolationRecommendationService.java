package com.smarttraffic.backend.utils;

import java.util.Locale;
import java.util.Map;

/** Maps violation types to safety guidance and law references. */
public final class ViolationRecommendationService {
    private static final Map<String, Recommendation> RECOMMENDATIONS = Map.of(
            "NO_HELMET", new Recommendation("Wearing a helmet reduces the risk of fatal head injuries by 70%. Always wear an ISI-certified helmet while riding.", "Under Motor Vehicles Act Section 129, riding without a helmet attracts a fine and your licence may be suspended for 3 months on repeat offence."),
            "SIGNAL_JUMPING", new Recommendation("Red light jumping is one of the leading causes of road accidents. Always stop at red signals.", "Under MV Act Section 119, signal jumping can lead to imprisonment up to 1 year on repeat offence."),
            "TRIPLE_RIDING", new Recommendation("Triple riding on a two-wheeler is dangerous and reduces vehicle control. Only 2 persons are permitted on a motorcycle.", "Repeated violations can lead to licence suspension."),
            "OVERSPEED", new Recommendation("Overspeeding doubles the risk of accidents. Always follow the speed limit in your zone.", "Under MV Act Section 183, overspeeding fines increase with each repeat offence."),
            "WRONG_SIDE", new Recommendation("Wrong-side driving is responsible for 12% of all road fatalities. Always drive on the left side of the road.", "This offence can result in licence cancellation."),
            "NO_SEATBELT", new Recommendation("Seatbelts reduce the risk of death in a crash by 45%. Always wear your seatbelt.", "Under MV Act Section 194B, not wearing a seatbelt attracts a fine for driver and all passengers."),
            "MOBILE_WHILE_DRIVING", new Recommendation("Using a mobile phone while driving increases accident risk by 4 times. Keep your phone away while driving.", "Under MV Act Section 184, this offence can lead to licence suspension."),
            "OVERLOADING", new Recommendation("Overloading affects vehicle braking and control, increasing accident risk. Follow the registered load capacity of your vehicle.", "Repeated overloading leads to vehicle impoundment.")
    );

    private ViolationRecommendationService() { }

    public static Recommendation getRecommendation(String violationType) {
        if (violationType == null) return Recommendation.EMPTY;
        return RECOMMENDATIONS.getOrDefault(violationType.trim().toUpperCase(Locale.ROOT), Recommendation.EMPTY);
    }

    public record Recommendation(String message, String lawReference) {
        private static final Recommendation EMPTY = new Recommendation("", "");
        public String text() { return message.isBlank() ? "" : message + " " + lawReference; }
    }
}
