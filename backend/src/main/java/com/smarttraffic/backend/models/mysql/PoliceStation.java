package com.smarttraffic.backend.models.mysql;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "police_stations")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class PoliceStation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String stationId;

    @Column(nullable = false)
    private String stationName;

    private String city;
    private String state;
    private String contact;

    /**
     * The geographic area/localities this station is responsible for.
     * e.g. "Andheri West, Andheri East, Jogeshwari"
     */
    private String jurisdiction;

    // created_at removed — not needed for a reference/seed table
}
