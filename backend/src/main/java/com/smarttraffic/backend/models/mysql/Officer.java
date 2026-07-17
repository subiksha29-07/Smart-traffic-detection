package com.smarttraffic.backend.models.mysql;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.*;

/**
 * Officer entity — synced from fake-police-api/officers.json
 *
 * id         : internal DB auto-increment (1, 2, 3 ...)
 * officerId  : business key from JSON  (OFF001, OFF002 ...)
 *
 * Same pattern as police_stations:
 *   id (bigint PK auto-increment) + stationId/officerId (varchar UNIQUE)
 *
 * No password — officers authenticate via email OTP only.
 */
@Entity
@Table(name = "officers")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class Officer {

    /** Internal DB sequence — never exposed in JSON */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Business key from officers.json e.g. "OFF001" */
    @Column(name = "officer_id", unique = true, nullable = false, length = 20)
    private String officerId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(unique = true, length = 100)
    private String email;

    @Column(length = 20)
    private String badge;

    @Column(name = "`rank`", length = 50)
    private String rank;

    @Column(length = 10)
    private String contact;

    @Column(name = "station_id", nullable = false, length = 20)
    private String stationId;

    @Builder.Default
    @JsonProperty("isActive")
    @Column(name = "is_active", nullable = false)
    private boolean isActive = true;
}
